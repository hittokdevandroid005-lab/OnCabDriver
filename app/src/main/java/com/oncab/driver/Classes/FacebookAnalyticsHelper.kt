package com.oncab.driver.Classes

import android.content.Context
import android.os.Bundle
import com.facebook.appevents.AppEventsConstants
import com.facebook.appevents.AppEventsLogger

object FacebookAnalyticsHelper {

    /**
     * Log a standard "Complete Registration" event.
     */
    fun logCompleteRegistration(context: Context, registrationMethod: String) {
        val logger = AppEventsLogger.newLogger(context)
        val params = Bundle()
        params.putString(AppEventsConstants.EVENT_PARAM_REGISTRATION_METHOD, registrationMethod)
        logger.logEvent(AppEventsConstants.EVENT_NAME_COMPLETED_REGISTRATION, params)
    }

    /**
     * Log when a user views specific content (like vehicle types).
     */
    fun logViewContent(context: Context, contentType: String, contentId: String) {
        val logger = AppEventsLogger.newLogger(context)
        val params = Bundle()
        params.putString(AppEventsConstants.EVENT_PARAM_CONTENT_TYPE, contentType)
        params.putString(AppEventsConstants.EVENT_PARAM_CONTENT_ID, contentId)
        logger.logEvent(AppEventsConstants.EVENT_NAME_VIEWED_CONTENT, params)
    }

    /**
     * Log an "Initiate Checkout" event.
     */
    fun logInitiateCheckout(context: Context, contentType: String, contentId: String, amount: Double) {
        val logger = AppEventsLogger.newLogger(context)
        val params = Bundle()
        params.putString(AppEventsConstants.EVENT_PARAM_CONTENT_TYPE, contentType)
        params.putString(AppEventsConstants.EVENT_PARAM_CONTENT_ID, contentId)
        logger.logEvent(AppEventsConstants.EVENT_NAME_INITIATED_CHECKOUT, amount, params)
    }

    /**
     * Log a "Purchase" event.
     */
    fun logPurchase(context: Context, amount: Double, currency: String, contentType: String, contentId: String) {
        val logger = AppEventsLogger.newLogger(context)
        val params = Bundle()
        params.putString(AppEventsConstants.EVENT_PARAM_CONTENT_TYPE, contentType)
        params.putString(AppEventsConstants.EVENT_PARAM_CONTENT_ID, contentId)
        params.putString(AppEventsConstants.EVENT_PARAM_CURRENCY, currency)
        logger.logPurchase(amount.toBigDecimal(), java.util.Currency.getInstance(currency), params)
    }

    /**
     * Log an "Add Payment Info" event.
     */
    fun logAddPaymentInfo(context: Context, success: Boolean) {
        val logger = AppEventsLogger.newLogger(context)
        val params = Bundle()
        params.putInt(AppEventsConstants.EVENT_PARAM_SUCCESS, if (success) 1 else 0)
        logger.logEvent(AppEventsConstants.EVENT_NAME_ADDED_PAYMENT_INFO, params)
    }

    /**
     * Log a custom "Contact" event.
     */
    fun logContact(context: Context) {
        val logger = AppEventsLogger.newLogger(context)
        logger.logEvent(AppEventsConstants.EVENT_NAME_CONTACT)
    }
}
