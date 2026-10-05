package com.oncab.driver.Network

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface BusApiService {
    @POST("api2/bus-driver/auth/login-otp")
    suspend fun sendLoginOtp(
        @Body params: Map<String, String>
    ): Response<ResponseBody>

    @POST("api2/bus-driver/auth/verify-otp")
    suspend fun verifyLoginOtp(
        @Body params: Map<String, String>
    ): Response<ResponseBody>

    @GET("api2/bus-driver/profile")
    suspend fun getProfile(
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @PUT("api2/bus-driver/profile")
    suspend fun updateProfile(
        @Body params: Map<String, String>,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @PATCH("api2/bus-driver/duty-status")
    suspend fun updateDutyStatus(
        @Body params: Map<String, String>,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/available-schedules")
    suspend fun getAvailableSchedules(
        @Body params: Map<String, String> = emptyMap(),
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/accept-assignment")
    suspend fun acceptAssignment(
        @Body params: Map<String, String>,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/my-assignments")
    suspend fun getMyAssignments(
        @Body params: Map<String, String> = emptyMap(),
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/assignments/{assignmentId}/start")
    suspend fun startAssignment(
        @Path("assignmentId") assignmentId: String,
        @Body params: Map<String, String> = emptyMap(),
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/assignments/{assignmentId}/complete")
    suspend fun completeAssignment(
        @Path("assignmentId") assignmentId: String,
        @Body params: Map<String, String> = emptyMap(),
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @GET("api2/bus-driver/assigned-trips")
    suspend fun getAssignedTrips(
        @Query("status") status: String? = null,
        @Query("date") date: String? = null,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @GET("api2/bus-driver/trips/{tripId}")
    suspend fun getTripById(
        @Path("tripId") tripId: String,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/trips/{tripId}/start")
    suspend fun startTripById(
        @Path("tripId") tripId: String,
        @Body params: Map<String, String> = emptyMap(),
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/trips/{tripId}/complete")
    suspend fun completeTripById(
        @Path("tripId") tripId: String,
        @Body params: Map<String, String> = emptyMap(),
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @GET("api2/bus-driver/trips/{tripId}/manifest")
    suspend fun getTripManifest(
        @Path("tripId") tripId: String,
        @Query("boarding_status") boardingStatus: String? = null,
        @Query("search") search: String? = null,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    // Driver home dashboard
    @GET("api2/bus-driver/home")
    suspend fun getDriverHome(
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    // Current active stop for a trip
    @GET("api2/bus-driver/trips/{tripId}/current-stop")
    suspend fun getCurrentStop(
        @Path("tripId") tripId: String,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    // Arrive at a specific stop with GPS
    @POST("api2/bus-driver/trips/{tripId}/stops/{stopId}/arrive")
    suspend fun arriveAtStop(
        @Path("tripId") tripId: String,
        @Path("stopId") stopId: String,
        @Body params: Map<String, String>, // latitude, longitude
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    // Get passengers for a specific stop
    @GET("api2/bus-driver/trips/{tripId}/stops/{stopId}/passengers")
    suspend fun getStopPassengers(
        @Path("tripId") tripId: String,
        @Path("stopId") stopId: String,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    // Complete boarding at a stop
    @POST("api2/bus-driver/trips/{tripId}/stops/{stopId}/complete")
    suspend fun completeStop(
        @Path("tripId") tripId: String,
        @Path("stopId") stopId: String,
        @Body params: Map<String, String>, // optional lat/long
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    // Mark a passenger as no-show at a stop
    @POST("api2/bus-driver/trips/{tripId}/stops/{stopId}/mark-no-show")
    suspend fun markNoShow(
        @Path("tripId") tripId: String,
        @Path("stopId") stopId: String,
        @Body params: Map<String, String>, // booking_id, reason
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/scan-boarding-pass")
    suspend fun scanBoardingPass(
        @Body params: Map<String, String>,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/confirm-boarding")
    suspend fun confirmBoarding(
        @Body params: Map<String, String>,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/manual-verify-boarding")
    suspend fun manualVerifyBoarding(
        @Body params: Map<String, String>,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus-driver/location/update")
    suspend fun updateLocation(
        @Body params: Map<String, String>,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @GET("api2/bus-driver/earnings")
    suspend fun getEarnings(
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @GET("api2/bus-driver/history")
    suspend fun getHistory(
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20,
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>

    @POST("api2/bus/routes")
    suspend fun getBusRoutes(
        @Body params: Map<String, String> = emptyMap(),
        @Header("Authorization") token: String? = null
    ): Response<ResponseBody>
}
