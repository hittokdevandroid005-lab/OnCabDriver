package com.oncab.driver.Network

import com.oncab.driver.BuildConfig

object Urls {
    const val BASE_URL = BuildConfig.SERVER_URL
    
    // Derived Base URLs
    val WEB_URL = BASE_URL.replace("/api", "")
    val IMAGE_URL = "$WEB_URL/images"

    const val ownersignUp = "$BASE_URL/owner-signup"
    const val getCity = "$BASE_URL/city"
    const val getCompany = "$BASE_URL/company"
    const val getcar_type = "$BASE_URL/car-type"
    const val model_type = "$BASE_URL/company-model"
    //splashupdateid
    const val updateDeviceId = "$BASE_URL/update-device-id"

    const val carSignUp = "$BASE_URL/car-signup"
    const val driversignup = "$BASE_URL/driver-signup"
    const val drivingLicence = "$BASE_URL/driver-license"

    const val accountStatus = "$BASE_URL/check-account-completing"
    const val driversignup2 = "$BASE_URL/driver-signup-second"
    const val driverotp = "$BASE_URL/driver-otp"
    const val verifyDriverOtp = "$BASE_URL/verify-driver-otp"
    const val driverlogin = "$BASE_URL/driver-login"
    const val update_profile = "$BASE_URL/update-profile"

    const val team = "$BASE_URL/team"
    const val total_earning = "$BASE_URL/total-earning"
    const val weekly_earning = "$BASE_URL/weekly-earning"

    const val wallet_history = "$BASE_URL/wallet-history"

    const val driverWallet = "$BASE_URL/driver-wallet"

    const val referral_code = "$BASE_URL/referral-code"

    const val notification = "$BASE_URL/notification"
    const val rechargePlan = "$BASE_URL/recharge-plan"
    const val driverhistory = "$BASE_URL/driver-recharge-all-history"
    const val rechargeoffer = "$BASE_URL/recharge-offer"
    const val offerApply = "$BASE_URL/offer-apply"
    const val driverRecharge = "$BASE_URL/driver-recharge"
    const val drivercheckingcheckout = "$BASE_URL/driver-checking-checkout"
    const val driveracceptdecline = "$BASE_URL/driver-accept-decline"
    const val drivertracking = "$BASE_URL/driver-tracking"
    const val driverstatus = "$BASE_URL/driver-status"
    const val driverpickupuserverify = "$BASE_URL/driver-pickup-user-verify"

    const val drivercurrentorderstatus = "$BASE_URL/driver-current-order-status"
    const val drivertripcomplete = "$BASE_URL/driver-trip-complete"
    const val driverTripPin = "$BASE_URL/driver-trip-pin"
    const val orderCancelDriver = "$BASE_URL/order-cancel-driver"
    const val driverOrderCancelReason = "$BASE_URL/driver-order-cancel-reason"
    const val userRating = "$BASE_URL/user-rating"
    const val driverorderlist = "$BASE_URL/driver-order-list"

    const val driver_inbox = "$BASE_URL/driver-inbox"
    const val driver_zone = "$BASE_URL/zone"
    const val vehicle_type = "$BASE_URL/vehicle-type"

    const val driverupdateprofile = "$BASE_URL/driver-update-profile"
    const val driverapprovestatus = "$BASE_URL/driver-approve-status"
    const val driverprofile = "$BASE_URL/driver-profile"
    const val driverWalletSummary = "$BASE_URL/driver-wallet-summary"
    const val logout = "$BASE_URL/driver-logout"
    const val claimSignupOffer = "$BASE_URL/claim-signup-offer"
    const val chat = "$BASE_URL/chat"
    const val referralHistory = "$BASE_URL/driver-referral-history"
    const val driverIncentive = "$BASE_URL/driver-incentive"
    const val claimDriverIncentive = "$BASE_URL/claim-driver-incentive"
    const val driver_custom_rate = "$BASE_URL/driver-custom-rate"
    const val driverValidateSession = "$BASE_URL/driver-validate-session"

    const val driverType = "$BASE_URL/driver-type"

    // Bank & Wallet 
    const val getDriverAccountDetails = "$BASE_URL/get-driver-account-details"
    const val requestDriverAccountEdit = "$BASE_URL/request-driver-account-edit"
    const val addDriverAccountDetails = "$BASE_URL/add-driver-account-details"
    const val walletWithdrawal = "$BASE_URL/wallet-withdrawal"
    const val withdrawalHistory = "$BASE_URL/withdrawal-history"

    const val terms = "https://oncab.in/terms-and-conditions"
    const val Privacy = "https://oncab.in/Privacy-and-policy"
}
