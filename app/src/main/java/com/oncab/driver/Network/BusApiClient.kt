package com.oncab.driver.Network

import android.content.Context
import com.oncab.driver.BuildConfig
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object BusApiClient {
    private const val DEFAULT_BASE_URL = "https://oncab.in/bus-operator-dev/"
  /*  private const val DEFAULT_BASE_URL = "https://oncab.in/oncabbus/"*/
    private val BASE_URL: String = DEFAULT_BASE_URL

    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE
    }

    private val authInterceptor = Interceptor { chain ->
        val original = chain.request()
        val requestBuilder = original.newBuilder()
            .header("Accept", "application/json")
            .header("X-Client-Type", "android")

        val context = appContext
        if (context != null) {
            val token = context.getSharedPreferences("loginPref", Context.MODE_PRIVATE)
                .getString("bus_token", "") ?: ""
            if (token.isNotEmpty() && original.header("Authorization") == null) {
                val bearerPrefix = "Bearer "
                val headerVal = bearerPrefix + token
                requestBuilder.header("Authorization", headerVal)
            }
        }

        chain.proceed(requestBuilder.build())
    }

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .addInterceptor(authInterceptor)
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val apiService: BusApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BusApiService::class.java)
    }
}
