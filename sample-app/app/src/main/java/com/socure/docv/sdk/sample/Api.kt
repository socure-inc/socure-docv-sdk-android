package com.socure.docv.sdk.sample

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.annotations.SerializedName
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.HeaderMap
import retrofit2.http.POST

private const val RISKOS_SANDBOX_URL = "https://riskos.sandbox.socure.com/"
private const val RISKOS_PRODUCTION_URL = "https://riskos.socure.com/"

// RiskOS API keys are environment-specific. Use RISKOS_PRODUCTION_URL with a production API key.
private const val BASE_URL = RISKOS_SANDBOX_URL

private const val DOC_REQUEST_PROVIDER = "SocureDocRequest"

fun evaluation(): EvaluationService {
    return Retrofit.Builder()
        .baseUrl(BASE_URL)
        .addConverterFactory(GsonConverterFactory.create())
        .client(OkHttpBuilder().getBuilder())
        .build().create(EvaluationService::class.java)
}

interface EvaluationService {
    @POST("api/evaluation")
    suspend fun createEvaluation(
        @HeaderMap headers: Map<String, String>,
        @Body request: EvaluationRequest
    ): EvaluationResponse
}

fun riskOsHeaders(apiKey: String): Map<String, String> = mapOf(
    "Content-Type" to "application/json",
    "Authorization" to "Bearer $apiKey"
)

fun docvEvaluationRequest(
    id: String,
    workflow: String,
    timestamp: String
) = EvaluationRequest(
    id = id,
    workflow = workflow,
    timestamp = timestamp,
    data = EvaluationRequest.Data(
        individual = EvaluationRequest.Individual(
            docv = EvaluationRequest.Docv()
        )
    )
)

// RFC 3339 in UTC. SimpleDateFormat rather than java.time, which needs API 26 (minSdk is 23).
fun evaluationTimestamp(date: Date = Date()): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(date)

data class EvaluationRequest(
    val id: String,
    val workflow: String,
    val timestamp: String,
    val data: Data
) {

    data class Data(val individual: Individual)

    data class Individual(val docv: Docv)

    // An empty docv object uses the Capture App flow marked Default in RiskOS. To choose another flow
    // or a fixed language, set config.
    data class Docv(val config: Config? = null)

    data class Config(
        @SerializedName("use_case_key") val useCaseKey: String? = null,
        val language: String? = null
    )
}

data class EvaluationResponse(
    @SerializedName("eval_id") val evalId: String?,
    val decision: String?,
    @SerializedName("eval_status") val evalStatus: String?,
    @SerializedName("data_enrichments") val dataEnrichments: List<DataEnrichment>?
) {

    // Match on enrichment_provider: enrichment_name can differ between workflows.
    fun docvTransactionToken(): String? = dataEnrichments
        ?.filter { it.enrichmentProvider == DOC_REQUEST_PROVIDER }
        ?.firstNotNullOfOrNull { it.response.docvTransactionToken() }

    data class DataEnrichment(
        @SerializedName("enrichment_provider") val enrichmentProvider: String?,
        // Raw JSON: each enrichment returns its own vendor's response shape, which may not be an object.
        val response: JsonElement?
    )
}

private fun JsonElement?.docvTransactionToken(): String? {
    val data = (this as? JsonObject)?.get("data") as? JsonObject
    return (data?.get("docvTransactionToken") as? JsonPrimitive)?.asString
}

fun debugLoggingInterceptor(
    logger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger.DEFAULT
) = HttpLoggingInterceptor(logger).apply {
    // Headers only: the request body can carry consumer PII.
    level = HttpLoggingInterceptor.Level.HEADERS
    // OkHttp logs every header in full unless told otherwise; this one holds the API key.
    redactHeader("Authorization")
}

class OkHttpBuilder {
    fun getBuilder(): OkHttpClient {
        with(OkHttpClient.Builder()) {
            readTimeout(120L, TimeUnit.SECONDS)
            connectTimeout(120L, TimeUnit.SECONDS)
            writeTimeout(120L, TimeUnit.SECONDS)

            if (BuildConfig.DEBUG) {
                addInterceptor(debugLoggingInterceptor())
            }
            return build()
        }
    }
}
