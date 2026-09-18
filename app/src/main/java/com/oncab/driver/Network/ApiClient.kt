package com.oncab.driver.Network

import com.oncab.driver.BuildConfig
import com.oncab.driver.Classes.SessionManager
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import android.content.Context
import android.content.Intent

object ApiClient {
    private const val BASE_URL = "${BuildConfig.SERVER_URL}/"
    private var sessionManager: SessionManager? = null

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE
    }

    fun init(context: Context) {
        sessionManager = SessionManager(context)
    }

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                val requestBuilder = originalRequest.newBuilder()
                    .header("Accept", "application/json")
                
                sessionManager?.let { manager ->
                    manager.getAuthToken()?.let { token ->
                        requestBuilder.header("Authorization", "Bearer $token")
                    }
                    manager.getSessionId()?.let { sessionId ->
                        requestBuilder.header("X-Session-ID", sessionId)
                    }
                }

                val request = requestBuilder.build()
                val response = chain.proceed(request)

                if (response.code == 401) {
                    sessionManager?.clearSession()
                    // Broadcast to all activities to redirect to Login
                    val intent = Intent("com.oncab.driver.ACTION_LOGOUT")
                    intent.setPackage(sessionManager?.context?.packageName) // Use package name for security
                    sessionManager?.context?.sendBroadcast(intent)
                }
                response
            }
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val apiService: ApiService by lazy {
        retrofit.create(ApiService::class.java)
    }
}
