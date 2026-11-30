package com.openjarvis.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class MCPClient(private val server: MCPServer) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            val response = sendRequest(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 1)
                    .put("method", "initialize")
                    .put(
                        "params",
                        JSONObject()
                            .put("protocolVersion", "2024-11-05")
                            .put("capabilities", JSONObject())
                            .put(
                                "clientInfo",
                                JSONObject()
                                    .put("name", "OpenJarvis")
                                    .put("version", "1.0")
                            )
                    )
            )

            response != null && !response.has("error")
        } catch (_: Exception) {
            false
        }
    }

    suspend fun listTools(): List<MCPTool> = withContext(Dispatchers.IO) {
        try {
            val response = sendRequest(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 2)
                    .put("method", "tools/list")
                    .put("params", JSONObject())
            ) ?: return@withContext emptyList()

            val tools = response.optJSONObject("result")
                ?.optJSONArray("tools") ?: JSONArray()

            buildList {
                for (i in 0 until tools.length()) {
                    val item = tools.optJSONObject(i) ?: continue
                    add(
                        MCPTool(
                            name = item.optString("name"),
                            description = item.optString("description"),
                            inputSchema = item.optJSONObject("inputSchema")
                                ?: JSONObject()
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun callTool(
        name: String,
        arguments: JSONObject
    ): String = withContext(Dispatchers.IO) {
        try {
            val response = sendRequest(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 3)
                    .put(
                        "method",
                        "tools/call"
                    )
                    .put(
                        "params",
                        JSONObject()
                            .put("name", name)
                            .put("arguments", arguments)
                    )
            ) ?: return@withContext "Errore: nessuna risposta dal server"

            if (response.has("error")) {
                return@withContext response.optJSONObject("error")
                    ?.optString("message")
                    ?: "Errore MCP"
            }

            val result = response.optJSONObject("result")
            val content = result?.optJSONArray("content")

            if (content != null && content.length() > 0) {
                val first = content.optJSONObject(0)
                first?.optString("text") ?: result.toString()
            } else {
                result?.toString() ?: "Operazione completata"
            }
        } catch (e: Exception) {
            "Errore: ${e.message}"
        }
    }

    private fun sendRequest(data: JSONObject): JSONObject? {
        val requestBody = data.toString().toRequestBody(mediaType)

        val requestBuilder = Request.Builder()
            .url(server.url)
            .post(requestBody)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json, text/event-stream")

        if (!server.apiKey.isNullOrBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer ${server.apiKey}")
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) return null

            val body = response.body?.string() ?: return null
            return JSONObject(body)
        }
    }
}

data class MCPServer(
    val id: String,
    val name: String,
    val url: String,
    val apiKey: String? = null,
    val enabled: Boolean = true
)

data class MCPTool(
    val name: String,
    val description: String,
    val inputSchema: JSONObject
)
