package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.runtime.AiWorkload
import `in`.diganta.aurabutler.runtime.ResponseQualityGate
import `in`.diganta.aurabutler.runtime.SafeEndpointValidator
import `in`.diganta.aurabutler.runtime.SecretRedactor
import `in`.diganta.aurabutler.runtime.StudentBudgetGuard
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Deep weather forecasting using NVIDIA Earth-2 (FourCastNet) with Nemotron/Gemini synthesis.
 *
 * Architecture:
 * 1. Try NVIDIA Earth-2 FourCastNet NIM endpoint for raw forecast tensors
 * 2. Fetch real-time meteorological data from Open-Meteo (keyless, always available)
 * 3. Synthesize with Nemotron 3 Ultra (preferred) or Gemini for human-readable deep forecast
 * 4. Graceful fallback chain: Earth-2 → Open-Meteo + Nemotron → Open-Meteo + Gemini → Open-Meteo only
 */
class Earth2WeatherProvider {

    data class WeatherForecast(
        val locationName: String,
        val latitude: Double,
        val longitude: Double,
        val forecastDays: Int,
        val summary: String,
        val dailyForecasts: List<DailyForecast>,
        val alerts: List<WeatherAlert>,
        val providerLabel: String,
        val modelUsed: String,
        val millis: Long
    )

    data class DailyForecast(
        val date: String,
        val tempMinC: Double,
        val tempMaxC: Double,
        val precipitationMm: Double,
        val precipitationProbability: Int,
        val windMaxKmh: Double,
        val windDirection: String,
        val pressureHpa: Double,
        val humidityAvg: Int,
        val conditions: String,
        val uvIndex: Double?
    )

    data class WeatherAlert(
        val severity: String,
        val event: String,
        val description: String,
        val effectiveEpochMs: Long,
        val expiresEpochMs: Long
    )

    suspend fun getDeepForecast(
        settings: ButlerSettings,
        latitude: Double,
        longitude: Double,
        locationName: String,
        days: Int = 10
    ): WeatherForecast = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val boundedDays = days.coerceIn(1, 16)

        // Step 1: Get real-time meteorological data from Open-Meteo (always available, no key needed)
        val liveMetrics = fetchLiveMeteoData(latitude, longitude, boundedDays)

        // Step 2: Try NVIDIA Earth-2 FourCastNet for raw forecast data
        val earth2Result = try {
            fetchEarth2Forecast(settings, latitude, longitude, boundedDays)
        } catch (e: Exception) {
            null
        }

        // Step 3: Synthesize with best available LLM (Nemotron 3 Ultra > Gemini > none)
        val synthesis = synthesizeForecast(
            locationName = locationName,
            latitude = latitude,
            longitude = longitude,
            days = boundedDays,
            liveMetrics = liveMetrics,
            earth2Data = earth2Result,
            settings = settings
        )

        WeatherForecast(
            locationName = locationName,
            latitude = latitude,
            longitude = longitude,
            forecastDays = boundedDays,
            summary = synthesis.summary,
            dailyForecasts = synthesis.dailyForecasts,
            alerts = synthesis.alerts,
            providerLabel = synthesis.providerLabel,
            modelUsed = synthesis.modelUsed,
            millis = System.currentTimeMillis() - startTime
        )
    }

    private data class LiveMeteoData(
        val current: JSONObject,
        val daily: JSONObject,
        val hourly: JSONObject?
    )

    private suspend fun fetchLiveMeteoData(lat: Double, lon: Double, days: Int): LiveMeteoData = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast?" +
            "latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m,wind_direction_10m,pressure_msl" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_direction_10m_dominant,uv_index_max,relative_humidity_2m_mean,pressure_msl_mean" +
            "&hourly=temperature_2m,precipitation,weather_code,wind_speed_10m,wind_direction_10m,relative_humidity_2m,pressure_msl" +
            "&forecast_days=$days&timezone=auto"

        val response = SafeHttpClient.postJson(
            endpoint = url,
            body = "",
            userAgent = "AURA-Butler-Android/0.21.0",
            connectTimeoutMs = 10000,
            readTimeoutMs = 30000,
            maxResponseBytes = 2 * 1024 * 1024
        )

        if (response.status !in 200..299) {
            throw IOException("Open-Meteo returned HTTP ${response.status}")
        }

        val root = JSONObject(response.body)
        LiveMeteoData(
            current = root.optJSONObject("current") ?: JSONObject(),
            daily = root.optJSONObject("daily") ?: JSONObject(),
            hourly = root.optJSONObject("hourly")
        )
    }

    private data class Earth2Result(
        val rawData: String,
        val modelUsed: String
    )

    private suspend fun fetchEarth2Forecast(
        settings: ButlerSettings,
        lat: Double,
        lon: Double,
        days: Int
    ): Earth2Result? = withContext(Dispatchers.IO) {
        val modelRoutingStore = `in`.diganta.aurabutler.data.ModelRoutingKeyStore(
            `in`.diganta.aurabutler.AuraApplication.instance ?: return@withContext null
        )
        val key = ModelRoutingKeyStore.resolveKey(
            modelRoutingStore.fourCastNetApiKey.orEmpty(),
            settings.nvidiaApiKey
        )
        if (key.isBlank()) return@withContext null

        val endpoint = modelRoutingStore.fourCastNetEndpoint.trim()
            .ifBlank { "https://climate.api.nvidia.com/v1/nvidia/fourcastnet" }
            .trimEnd('/')

        val budgetLease = StudentBudgetGuard.tryReserve(AiWorkload.TEXT, endpoint)
        if (!budgetLease.allowed) return@withContext null

        try {
            // FourCastNet expects a specific input format
            val body = JSONObject()
                .put("latitude", lat)
                .put("longitude", lon)
                .put("forecast_days", days)
                .put("variables", JSONArray().put("temperature").put("wind_u").put("wind_v").put("pressure").put("humidity"))
                .put("format", "json")

            val response = SafeHttpClient.postJsonFollowingTrustedRedirects(
                endpoint = endpoint,
                body = body.toString(),
                bearerToken = key,
                userAgent = "AURA-Butler-Android/0.21.0",
                connectTimeoutMs = 15000,
                readTimeoutMs = 120000,
                maxResponseBytes = 8 * 1024 * 1024,
                maxRedirects = 3
            )

            if (response.status !in 200..299) {
                StudentBudgetGuard.release(budgetLease)
                return@withContext null
            }

            StudentBudgetGuard.commit(budgetLease)
            Earth2Result(response.body, "fourcastnet")
        } catch (e: Exception) {
            StudentBudgetGuard.release(budgetLease)
            null
        }
    }

    private data class SynthesisResult(
        val summary: String,
        val dailyForecasts: List<DailyForecast>,
        val alerts: List<WeatherAlert>,
        val providerLabel: String,
        val modelUsed: String
    )

    private suspend fun synthesizeForecast(
        locationName: String,
        latitude: Double,
        longitude: Double,
        days: Int,
        liveMetrics: LiveMeteoData,
        earth2Data: Earth2Result?,
        settings: ButlerSettings
    ): SynthesisResult = withContext(Dispatchers.IO) {
        // Try Nemotron 3 Ultra first
        val modelRoutingStore = `in`.diganta.aurabutler.data.ModelRoutingKeyStore(
            `in`.diganta.aurabutler.AuraApplication.instance ?: throw IOException("App context not available")
        )
        val nvidiaReady = NvidiaAiProvider.isChatReady(modelRoutingStore, settings)
        val geminiReady = settings.geminiApiKey.isNotBlank()

        val prompt = buildWeatherPrompt(
            locationName, latitude, longitude, days, liveMetrics, earth2Data
        )

        // Try NVIDIA Nemotron 3 Ultra
        if (nvidiaReady) {
            try {
                return@withContext synthesizeWithNvidia(prompt, settings, modelRoutingStore)
            } catch (e: Exception) {
                // Fall through
            }
        }

        // Try Gemini
        if (geminiReady) {
            try {
                return@withContext synthesizeWithGemini(prompt, settings)
            } catch (e: Exception) {
                // Fall through
            }
        }

        // Fallback: structured Open-Meteo only
        return@withContext buildStructuredFallback(locationName, liveMetrics, days)
    }

    private suspend fun synthesizeWithNvidia(
        prompt: String,
        settings: ButlerSettings,
        modelRoutingStore: ModelRoutingKeyStore
    ): SynthesisResult {
        val key = ModelRoutingKeyStore.resolveKey(
            modelRoutingStore.nemotronApiKey.orEmpty(),
            settings.nvidiaApiKey
        )
        require(key.isNotBlank()) { "NVIDIA key required" }

        val model = NvidiaRules.CHAT_MODEL
        val endpoint = SafeEndpointValidator.normalizeOpenAiEndpoint(
            "https://integrate.api.nvidia.com/v1/chat/completions"
        )

        val budgetLease = StudentBudgetGuard.tryReserve(AiWorkload.TEXT, endpoint)
        if (!budgetLease.allowed) throw IOException(budgetLease.message)

        try {
            val body = JSONObject()
                .put("model", model)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", WEATHER_SYSTEM_PROMPT))
                    .put(JSONObject().put("role", "user").put("content", prompt))
                )
                .put("temperature", 0.1)
                .put("max_tokens", 16384)
                .put("top_p", 0.95)
                .put("stream", false)
                .put("chat_template_kwargs", JSONObject().put("enable_thinking", true))

            val response = SafeHttpClient.postJsonFollowingTrustedRedirects(
                endpoint = endpoint,
                body = body.toString(),
                bearerToken = key,
                userAgent = "AURA-Butler-Android/0.21.0",
                connectTimeoutMs = 15000,
                readTimeoutMs = 120000,
                maxResponseBytes = 4 * 1024 * 1024,
                maxRedirects = 3
            )

            if (response.status !in 200..299) {
                throw IOException("NVIDIA Nemotron returned HTTP ${response.status}")
            }

            val content = JSONObject(response.body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            val formatted = ResponseQualityGate.forDisplay(content, settings.responseStyle)
            StudentBudgetGuard.commit(budgetLease)

            return parseWeatherSynthesis(formatted, "Nemotron 3 Ultra", "NVIDIA Nemotron 3 Ultra + Earth-2")
        } catch (e: Exception) {
            StudentBudgetGuard.release(budgetLease)
            throw e
        }
    }

    private suspend fun synthesizeWithGemini(
        prompt: String,
        settings: ButlerSettings
    ): SynthesisResult {
        val key = settings.geminiApiKey.trim()
        require(key.isNotBlank()) { "Gemini key required" }

        val model = settings.geminiModel.trim().ifBlank { "gemini-3.5-flash-lite" }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        val budgetLease = StudentBudgetGuard.tryReserve(AiWorkload.TEXT, endpoint)
        if (!budgetLease.allowed) throw IOException(budgetLease.message)

        try {
            val body = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", WEATHER_SYSTEM_PROMPT))
                    )
                )
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    )
                )
                .put("generationConfig", JSONObject()
                    .put("temperature", 0.1)
                    .put("maxOutputTokens", 16384)
                    .put("topP", 0.95)
                    .put("topK", 40)
                )
                .put("safetySettings", JSONArray().apply {
                    put(JSONObject().put("category", "HARM_CATEGORY_HARASSMENT").put("threshold", "BLOCK_ONLY_HIGH"))
                    put(JSONObject().put("category", "HARM_CATEGORY_HATE_SPEECH").put("threshold", "BLOCK_ONLY_HIGH"))
                    put(JSONObject().put("category", "HARM_CATEGORY_SEXUALLY_EXPLICIT").put("threshold", "BLOCK_ONLY_HIGH"))
                    put(JSONObject().put("category", "HARM_CATEGORY_DANGEROUS_CONTENT").put("threshold", "BLOCK_ONLY_HIGH"))
                })

            val response = SafeHttpClient.postJson(
                endpoint = endpoint,
                body = body.toString(),
                userAgent = "AURA-Butler-Android/0.21.0",
                connectTimeoutMs = 15000,
                readTimeoutMs = 120000,
                maxResponseBytes = 4 * 1024 * 1024,
                extraHeaders = mapOf("x-goog-api-key" to key)
            )

            if (response.status !in 200..299) {
                throw IOException("Gemini returned HTTP ${response.status}")
            }

            val content = JSONObject(response.body)
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            val formatted = ResponseQualityGate.forDisplay(content, settings.responseStyle)
            StudentBudgetGuard.commit(budgetLease)

            return parseWeatherSynthesis(formatted, "Gemini", "Gemini + Earth-2/Open-Meteo")
        } catch (e: Exception) {
            StudentBudgetGuard.release(budgetLease)
            throw e
        }
    }

    private fun buildWeatherPrompt(
        locationName: String,
        latitude: Double,
        longitude: Double,
        days: Int,
        liveMetrics: LiveMeteoData,
        earth2Data: Earth2Result?
    ): String {
        val sb = StringBuilder()
        sb.append("Generate a detailed $days-day weather forecast for $locationName (${latitude}, ${longitude}).\n\n")
        sb.append("CURRENT CONDITIONS (Open-Meteo real-time):\n")
        sb.append(liveMetrics.current.toString(2)).append("\n\n")
        sb.append("DAILY FORECAST DATA (Open-Meteo, $days days):\n")
        sb.append(liveMetrics.daily.toString(2)).append("\n\n")

        if (earth2Data != null) {
            sb.append("EARTH-2 FOURCASTNET RAW OUTPUT:\n")
            sb.append(earth2Data.rawData.take(10000)).append("\n\n")
            sb.append("Note: Earth-2 data is raw model output. Synthesize with Open-Meteo observations for accuracy.\n\n")
        }

        sb.append("""
            Produce a JSON response with exactly this structure:
            {
              "summary": "Executive summary paragraph (3-5 sentences)",
              "daily": [
                {
                  "date": "YYYY-MM-DD",
                  "temp_min_c": 12.5,
                  "temp_max_c": 24.3,
                  "precipitation_mm": 0.0,
                  "precipitation_probability": 10,
                  "wind_max_kmh": 15.2,
                  "wind_direction": "SW",
                  "pressure_hpa": 1013.5,
                  "humidity_avg": 65,
                  "conditions": "Partly cloudy",
                  "uv_index": 5.2
                }
              ],
              "alerts": [
                {"severity": "moderate", "event": "Heat Advisory", "description": "...", "effective": 1234567890000, "expires": 1234567890000}
              ]
            }

            Rules:
            - Include exactly $days daily entries
            - Use Open-Meteo data as ground truth; Earth-2 refines patterns
            - Conditions: use WMO weather code mapping
            - Wind direction: convert degrees to N/NE/E/SE/S/SW/W/NW
            - Alerts: only if severe weather codes present
            - All numeric values as numbers, not strings
        """.trimIndent())

        return sb.toString()
    }

    private fun parseWeatherSynthesis(
        content: String,
        modelName: String,
        providerLabel: String
    ): SynthesisResult {
        try {
            val json = JSONObject(content)
            val summary = json.optString("summary").trim()
            val dailyArray = json.optJSONArray("daily") ?: JSONArray()
            val alertsArray = json.optJSONArray("alerts") ?: JSONArray()

            val daily = mutableListOf<DailyForecast>()
            for (i in 0 until dailyArray.length()) {
                val item = dailyArray.optJSONObject(i) ?: continue
                daily.add(DailyForecast(
                    date = item.optString("date"),
                    tempMinC = item.optDouble("temp_min_c", 0.0),
                    tempMaxC = item.optDouble("temp_max_c", 0.0),
                    precipitationMm = item.optDouble("precipitation_mm", 0.0),
                    precipitationProbability = item.optInt("precipitation_probability", 0),
                    windMaxKmh = item.optDouble("wind_max_kmh", 0.0),
                    windDirection = item.optString("wind_direction", "N"),
                    pressureHpa = item.optDouble("pressure_hpa", 1013.25),
                    humidityAvg = item.optInt("humidity_avg", 50),
                    conditions = item.optString("conditions", "Clear"),
                    uvIndex = item.optDouble("uv_index", 0.0).takeIf { it > 0 }
                ))
            }

            val alerts = mutableListOf<WeatherAlert>()
            for (i in 0 until alertsArray.length()) {
                val item = alertsArray.optJSONObject(i) ?: continue
                alerts.add(WeatherAlert(
                    severity = item.optString("severity", "minor"),
                    event = item.optString("event", "Weather Alert"),
                    description = item.optString("description", ""),
                    effectiveEpochMs = item.optLong("effective", System.currentTimeMillis()),
                    expiresEpochMs = item.optLong("expires", System.currentTimeMillis() + 86400000)
                ))
            }

            return SynthesisResult(summary, daily, alerts, providerLabel, modelName)
        } catch (e: Exception) {
            // Parsing failed, fall back to structured
            throw IOException("Failed to parse weather synthesis: ${e.message}")
        }
    }

    private fun buildStructuredFallback(
        locationName: String,
        liveMetrics: LiveMeteoData,
        days: Int
    ): SynthesisResult {
        val daily = liveMetrics.daily
        val dates = daily.optJSONArray("time") ?: JSONArray()
        val tempMax = daily.optJSONArray("temperature_2m_max") ?: JSONArray()
        val tempMin = daily.optJSONArray("temperature_2m_min") ?: JSONArray()
        val precip = daily.optJSONArray("precipitation_sum") ?: JSONArray()
        val precipProb = daily.optJSONArray("precipitation_probability_max") ?: JSONArray()
        val windMax = daily.optJSONArray("wind_speed_10m_max") ?: JSONArray()
        val windDir = daily.optJSONArray("wind_direction_10m_dominant") ?: JSONArray()
        val uvMax = daily.optJSONArray("uv_index_max") ?: JSONArray()
        val humidity = daily.optJSONArray("relative_humidity_2m_mean") ?: JSONArray()
        val pressure = daily.optJSONArray("pressure_msl_mean") ?: JSONArray()
        val weatherCodes = daily.optJSONArray("weather_code") ?: JSONArray()

        val dailyForecasts = mutableListOf<DailyForecast>()
        for (i in 0 until minOf(days, dates.length())) {
            val code = weatherCodes.optInt(i, 0)
            dailyForecasts.add(DailyForecast(
                date = dates.optString(i),
                tempMinC = tempMin.optDouble(i, 0.0),
                tempMaxC = tempMax.optDouble(i, 0.0),
                precipitationMm = precip.optDouble(i, 0.0),
                precipitationProbability = precipProb.optInt(i, 0),
                windMaxKmh = (windMax.optDouble(i, 0.0) * 3.6), // m/s to km/h
                windDirection = degreesToCompass(windDir.optDouble(i, 0.0)),
                pressureHpa = pressure.optDouble(i, 1013.25),
                humidityAvg = humidity.optInt(i, 50),
                conditions = wmoCodeToString(code),
                uvIndex = uvMax.optDouble(i, 0.0).takeIf { it > 0 }
            ))
        }

        val summary = "Forecast for $locationName based on Open-Meteo data. " +
            "${dailyForecasts.size}-day outlook: " +
            dailyForecasts.take(3).joinToString(", ") { "${it.date}: ${it.conditions}, ${it.tempMinC.toInt()}-${it.tempMaxC.toInt()}°C" } +
            if (dailyForecasts.size > 3) "..." else "."

        return SynthesisResult(
            summary = summary,
            dailyForecasts = dailyForecasts,
            alerts = emptyList(),
            providerLabel = "Open-Meteo (structured)",
            modelUsed = "none (deterministic)"
        )
    }

    private fun wmoCodeToString(code: Int): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Light/moderate/heavy drizzle"
        56, 57 -> "Freezing drizzle"
        61, 63, 65 -> "Light/moderate/heavy rain"
        66, 67 -> "Freezing rain"
        71, 73, 75 -> "Light/moderate/heavy snow"
        77 -> "Snow grains"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Unknown"
    }

    private fun degreesToCompass(degrees: Double): String {
        val dirs = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        val index = ((degrees + 11.25) / 22.5).toInt() % 16
        return dirs[index]
    }

    companion object {
        private val WEATHER_SYSTEM_PROMPT = """
            You are AURA's deep weather forecasting specialist. You receive real-time Open-Meteo observations
            and optionally raw Earth-2 FourCastNet model output. Synthesize an accurate, human-readable forecast.

            Output ONLY valid JSON matching the exact structure requested. No markdown, no extra text.
            Use Open-Meteo as ground truth; Earth-2 refines atmospheric patterns.
            Be precise with numbers. Include uncertainty where models disagree.
        """.trimIndent()
    }
}