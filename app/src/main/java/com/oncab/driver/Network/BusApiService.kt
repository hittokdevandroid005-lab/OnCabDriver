package com.oncab.driver.Network

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.FieldMap
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface BusApiService {
    @FormUrlEncoded
    @POST("api/bus-driver/auth/login-otp")
    suspend fun sendLoginOtp(
        @FieldMap params: Map<String, String>
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("api/bus-driver/auth/verify-otp")
    suspend fun verifyLoginOtp(
        @FieldMap params: Map<String, String>
    ): Response<ResponseBody>

    @GET("api/bus-driver/profile")
    suspend fun getProfile(
        @Header("Authorization") token: String
    ): Response<ResponseBody>

    @PATCH("api/bus-driver/duty-status")
    suspend fun updateDutyStatus(
        @Header("Authorization") token: String,
        @Body params: Map<String, String>
    ): Response<ResponseBody>

    @GET("api/bus-driver/assigned-trips")
    suspend fun getAssignedTrips(
        @Header("Authorization") token: String,
        @Query("status") status: String? = null,
        @Query("date") date: String? = null
    ): Response<ResponseBody>

    @GET("api/bus-driver/trips/{tripId}/manifest")
    suspend fun getTripManifest(
        @Header("Authorization") token: String,
        @Path("tripId") tripId: Int
    ): Response<ResponseBody>

    @POST("api/bus-driver/trips/{tripId}/start")
    suspend fun startTrip(
        @Header("Authorization") token: String,
        @Path("tripId") tripId: Int
    ): Response<ResponseBody>

    @POST("api/bus-driver/trips/{tripId}/complete")
    suspend fun completeTrip(
        @Header("Authorization") token: String,
        @Path("tripId") tripId: Int
    ): Response<ResponseBody>

    @POST("api/bus-driver/scan-boarding-pass")
    suspend fun scanBoardingPass(
        @Header("Authorization") token: String,
        @Body params: Map<String, Any>
    ): Response<ResponseBody>

    @POST("api/bus-driver/confirm-boarding")
    suspend fun confirmBoarding(
        @Header("Authorization") token: String,
        @Body params: Map<String, Any>
    ): Response<ResponseBody>

    @POST("api/bus-driver/location/update")
    suspend fun updateLocation(
        @Header("Authorization") token: String,
        @Body params: Map<String, Any>
    ): Response<ResponseBody>

    @GET("api/bus-driver/earnings")
    suspend fun getEarnings(
        @Header("Authorization") token: String
    ): Response<ResponseBody>

    @GET("api/bus-driver/history")
    suspend fun getHistory(
        @Header("Authorization") token: String,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 10
    ): Response<ResponseBody>
}
