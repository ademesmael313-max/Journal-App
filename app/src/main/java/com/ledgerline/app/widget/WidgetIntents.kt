package com.ledgerline.app.widget

import android.content.Context
import android.content.Intent
import com.ledgerline.app.MainActivity

/**
 * Deep links from the home-screen widget into MainActivity. The destination
 * travels as an intent extra; MainActivity only honours it after the app
 * lock gate has passed (LedgerlineRoot is composed only when unlocked),
 * so widget taps always go through authentication first when lock is on.
 */
object WidgetIntents {

    const val EXTRA_DESTINATION = "com.ledgerline.app.extra.WIDGET_DESTINATION"

    const val DEST_TODAY = "today"
    const val DEST_ADD_TRADE = "add_trade"

    fun todayIntent(context: Context): Intent = intent(context, DEST_TODAY)

    fun addTradeIntent(context: Context): Intent = intent(context, DEST_ADD_TRADE)

    private fun intent(context: Context, destination: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_DESTINATION, destination)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
}
