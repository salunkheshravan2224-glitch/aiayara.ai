package com.example.data.remote

import com.example.data.model.WeatherInfo
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GeocodingResponse(
    val results: List<GeocodingResult>? = null
)

@JsonClass(generateAdapter = true)
data class GeocodingResult(
    val name: String = "",
    val country: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class OpenMeteoResponse(
    val current: CurrentWeatherDto? = null
)

@JsonClass(generateAdapter = true)
data class CurrentWeatherDto(
    @Json(name = "temperature_2m") val temperature2m: Double = 0.0,
    @Json(name = "apparent_temperature") val apparentTemperature: Double = 0.0,
    @Json(name = "relative_humidity_2m") val relativeHumidity2m: Int = 0,
    @Json(name = "wind_speed_10m") val windSpeed10m: Double = 0.0,
    @Json(name = "weather_code") val weatherCode: Int = 0,
    @Json(name = "is_day") val isDay: Int = 1
)

interface GeocodingApi {
    @GET("v1/search")
    suspend fun searchCity(
        @Query("name") name: String,
        @Query("count") count: Int = 1,
        @Query("language") language: String = "en",
        @Query("format") format: String = "json"
    ): GeocodingResponse
}

interface OpenMeteoApi {
    @GET("v1/forecast")
    suspend fun getCurrentWeather(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m",
        @Query("timezone") timezone: String = "auto"
    ): OpenMeteoResponse
}

class WeatherRepository {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val geocodingApi: GeocodingApi = Retrofit.Builder()
        .baseUrl("https://geocoding-api.open-meteo.com/")
        .client(okHttp)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GeocodingApi::class.java)

    private val weatherApi: OpenMeteoApi = Retrofit.Builder()
        .baseUrl("https://api.open-meteo.com/")
        .client(okHttp)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(OpenMeteoApi::class.java)

    suspend fun fetchWeatherByCity(city: String): Result<WeatherInfo> = withContext(Dispatchers.IO) {
        try {
            val trimmed = city.trim().ifEmpty { "Pune" }
            val geo = geocodingApi.searchCity(trimmed)
            val match = geo.results?.firstOrNull()
                ?: return@withContext Result.failure(IllegalArgumentException("City \"$trimmed\" not found."))
            val forecast = weatherApi.getCurrentWeather(match.latitude, match.longitude)
            val cur = forecast.current
                ?: return@withContext Result.failure(IllegalStateException("Weather data unavailable."))
            Result.success(
                WeatherInfo(
                    cityName = match.name.ifBlank { trimmed },
                    country = match.country,
                    temperatureC = cur.temperature2m,
                    feelsLikeC = cur.apparentTemperature,
                    humidityPercent = cur.relativeHumidity2m,
                    windKmh = cur.windSpeed10m,
                    condition = wmoCodeToCondition(cur.weatherCode),
                    weatherCode = cur.weatherCode,
                    isDay = cur.isDay == 1
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchWeatherByCoordinates(
        latitude: Double,
        longitude: Double,
        label: String = "Current Location"
    ): Result<WeatherInfo> = withContext(Dispatchers.IO) {
        try {
            val forecast = weatherApi.getCurrentWeather(latitude, longitude)
            val cur = forecast.current
                ?: return@withContext Result.failure(IllegalStateException("Weather data unavailable."))
            Result.success(
                WeatherInfo(
                    cityName = label,
                    country = "",
                    temperatureC = cur.temperature2m,
                    feelsLikeC = cur.apparentTemperature,
                    humidityPercent = cur.relativeHumidity2m,
                    windKmh = cur.windSpeed10m,
                    condition = wmoCodeToCondition(cur.weatherCode),
                    weatherCode = cur.weatherCode,
                    isDay = cur.isDay == 1
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun wmoCodeToCondition(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75 -> "Snowfall"
        77 -> "Snow grains"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Clear"
    }
}
