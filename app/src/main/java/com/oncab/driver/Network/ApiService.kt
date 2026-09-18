package com.oncab.driver.Network

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FieldMap
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST

interface ApiService {

    @FormUrlEncoded
    @POST("update-device-id")
    suspend fun updateDeviceId(
        @Field("user_id") userId: String,
        @Field("device_id") deviceId: String
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("driver-otp")
    suspend fun getDriverOtp(
        @FieldMap params: Map<String, String>
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("verify-driver-otp")
    suspend fun verifyDriverOtp(
        @FieldMap params: Map<String, String>
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("driver-login")
    suspend fun driverLogin(
        @FieldMap params: Map<String, String>
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("driver-referral-qrcode")
    suspend fun getDriverReferralQr(
        @Field("driver_id") driverId: String
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("add-driver-account-details")
    suspend fun addDriverAccountDetails(
        @Field("user_id") userId: String,
        @Field("account_type") accountType: String,
        @Field("account_holder_name") holderName: String,
        @Field("bank_name") bankName: String,
        @Field("account_number") account: String,
        @Field("ifsc_code") ifsc: String,
        @Field("branch_name") branch: String,
        @Field("upi_id") upi: String?
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("wallet-withdrawal")
    suspend fun walletWithdrawal(
        @Field("user_id") userId: String,
        @Field("amount") amount: String,
        @Field("type") type: String
    ): Response<ResponseBody>

    @POST
    suspend fun postMultipart(
        @retrofit2.http.Url url: String,
        @retrofit2.http.Body body: okhttp3.RequestBody
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST
    suspend fun postForm(
        @retrofit2.http.Url url: String,
        @FieldMap params: Map<String, String>
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("driver-logout")
    suspend fun driverLogout(
        @Field("driver_id") driverId: String
    ): Response<ResponseBody>

    @POST("confirm-device-switch")
    suspend fun confirmDeviceSwitch(
        @retrofit2.http.Body request: DeviceSwitchRequest
    ): Response<ResponseBody>

    @POST("driver-validate-session")
    suspend fun validateSession(
        @retrofit2.http.Body request: SessionValidationRequest
    ): Response<SessionValidationResponse>

    @retrofit2.http.GET
    suspend fun getRequest(
        @retrofit2.http.Url url: String
    ): Response<ResponseBody>

    // --- BUS DRIVER APIS ---
    @FormUrlEncoded
    @POST("/bus-driver/available-schedules")
    suspend fun getAvailableSchedules(
        @Field("driver_id") driverId: String
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("/bus-driver/accept-assignment")
    suspend fun acceptAssignment(
        @Field("driver_id") driverId: String,
        @Field("schedule_id") scheduleId: String
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("/bus-driver/my-assignments")
    suspend fun getMyAssignments(
        @Field("driver_id") driverId: String
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("/bus-driver/start-trip")
    suspend fun startBusTrip(
        @Field("driver_id") driverId: String,
        @Field("assignment_id") assignmentId: String
    ): Response<ResponseBody>

    @FormUrlEncoded
    @POST("api/bus-driver/complete-trip")
    suspend fun completeBusTrip(
        @Field("driver_id") driverId: String,
        @Field("assignment_id") assignmentId: String
    ): Response<ResponseBody>

    @POST("/bus-driver/scan-boarding-pass")
    suspend fun scanBoardingPass(
        @retrofit2.http.Body body: Map<String, String>
    ): Response<ResponseBody>

    @POST("/bus-driver/confirm-boarding")
    suspend fun confirmBoarding(
        @retrofit2.http.Body body: Map<String, String>
    ): Response<ResponseBody>
}

data class SessionValidationRequest(
    val session_id: String
)

data class DeviceSwitchRequest(
    val mobile: String,
    val device_id: String,
    val confirm_switch: Boolean
)

data class SessionValidationResponse(
    val status: Int,
    val message: String,
    val valid: Boolean,
    val data: SessionData?
)

data class SessionData(
    val session_id: String,
    val driver_id: Int,
    val expires_at: String?,
    val last_activity: String?
)
