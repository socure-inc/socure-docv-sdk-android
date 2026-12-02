package com.socure.docv.sdk.sample

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.util.Date
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// All values below are synthetic.
class EvaluationApiTest {

    private val gson = Gson()

    @Test
    fun `given a DocV evaluation request, when serialized, then it uses the RiskOS evaluation schema`() {
        val request = docvEvaluationRequest(
            id = "test-eval-1",
            workflow = "test_workflow",
            timestamp = "2025-01-08T14:57:42.089Z"
        )

        val json = JsonParser.parseString(gson.toJson(request)).asJsonObject

        val expected = JsonParser.parseString(
            """
            {
              "id": "test-eval-1",
              "workflow": "test_workflow",
              "timestamp": "2025-01-08T14:57:42.089Z",
              "data": { "individual": { "docv": {} } }
            }
            """
        )
        assertEquals(expected, json)
    }

    @Test
    fun `given a date, when formatting the evaluation timestamp, then it is RFC 3339 in UTC`() {
        val date = Date(1736348262089L)

        val timestamp = evaluationTimestamp(date)

        assertEquals("2025-01-08T14:57:42.089Z", timestamp)
    }

    @Test
    fun `given a RiskOS API key, when building headers, then the key is sent as a Bearer token`() {
        val headers = riskOsHeaders("test-api-key")

        val expected = mapOf(
            "Content-Type" to "application/json",
            "Authorization" to "Bearer test-api-key"
        )
        assertEquals(expected, headers)
    }

    @Test
    fun `given a response with a SocureDocRequest enrichment, when reading the token, then it is found by enrichment provider`() {
        val response = gson.fromJson(
            """
            {
              "eval_id": "test-eval-id",
              "decision": "REVIEW",
              "eval_status": "evaluation_paused",
              "data_enrichments": [
                {
                  "enrichment_name": "Watchlist",
                  "enrichment_provider": "Socure",
                  "response": { "data": { "docvTransactionToken": "wrong-token" } }
                },
                {
                  "enrichment_name": "Document Request",
                  "enrichment_provider": "SocureDocRequest",
                  "status_code": 200,
                  "response": { "data": { "docvTransactionToken": "test-docv-token" } }
                }
              ]
            }
            """,
            EvaluationResponse::class.java
        )

        val token = response.docvTransactionToken()

        assertEquals("test-docv-token", token)
    }

    @Test
    fun `given another enrichment whose response data is not an object, when reading the token, then it is still found`() {
        val response = gson.fromJson(
            """
            {
              "data_enrichments": [
                { "enrichment_provider": "Vendor", "response": { "data": [] } },
                { "enrichment_provider": "Vendor", "response": "raw vendor text" },
                {
                  "enrichment_provider": "SocureDocRequest",
                  "response": { "data": { "docvTransactionToken": "test-docv-token" } }
                }
              ]
            }
            """,
            EvaluationResponse::class.java
        )

        val token = response.docvTransactionToken()

        assertEquals("test-docv-token", token)
    }

    @Test
    fun `given two SocureDocRequest enrichments where only the second has a token, when reading the token, then the second is used`() {
        val response = gson.fromJson(
            """
            {
              "data_enrichments": [
                { "enrichment_provider": "SocureDocRequest", "status_code": 500, "response": { "data": null } },
                {
                  "enrichment_provider": "SocureDocRequest",
                  "response": { "data": { "docvTransactionToken": "test-docv-token" } }
                }
              ]
            }
            """,
            EvaluationResponse::class.java
        )

        val token = response.docvTransactionToken()

        assertEquals("test-docv-token", token)
    }

    @Test
    fun `given a response without a SocureDocRequest enrichment, when reading the token, then it is null`() {
        val response = gson.fromJson(
            """
            {
              "eval_id": "test-eval-id",
              "decision": "REJECT",
              "data_enrichments": [
                { "enrichment_provider": "Socure", "response": { "data": {} } }
              ]
            }
            """,
            EvaluationResponse::class.java
        )

        val token = response.docvTransactionToken()

        assertNull(token)
    }

    @Test
    fun `given a SocureDocRequest enrichment without response data, when reading the token, then it is null`() {
        val response = gson.fromJson(
            """
            {
              "eval_id": "test-eval-id",
              "data_enrichments": [
                { "enrichment_provider": "SocureDocRequest", "status_code": 500, "response": {} }
              ]
            }
            """,
            EvaluationResponse::class.java
        )

        val token = response.docvTransactionToken()

        assertNull(token)
    }

    @Test
    fun `given the debug logging interceptor, when a request with a body is logged, then the body is not logged`() {
        val logLines = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(debugLoggingInterceptor { logLines += it })
            // Answers in place of the server, so no request leaves the test.
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(201)
                    .message("Created")
                    .body("""{"eval_id":"test-response-marker"}""".toResponseBody())
                    .build()
            }
            .build()
        val request = Request.Builder()
            .url("https://riskos.sandbox.socure.com/api/evaluation")
            .post("""{"given_name":"test-request-marker"}""".toRequestBody())
            .build()

        client.newCall(request).execute().close()

        assertFalse(logLines.any { it.contains("test-request-marker") || it.contains("test-response-marker") })
    }

    @Test
    fun `given the debug logging interceptor, when a request is logged, then the Authorization value is redacted`() {
        val logLines = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(debugLoggingInterceptor { logLines += it })
            // Answers in place of the server, so no request leaves the test.
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(201)
                    .message("Created")
                    .body("".toResponseBody())
                    .build()
            }
            .build()
        val request = Request.Builder()
            .url("https://riskos.sandbox.socure.com/api/evaluation")
            .header("Authorization", "Bearer test-api-key")
            .build()

        client.newCall(request).execute().close()

        assertTrue(logLines.contains("Authorization: ██"))
        assertFalse(logLines.any { it.contains("test-api-key") })
    }
}
