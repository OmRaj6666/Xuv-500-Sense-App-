package org.opensense.app

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import org.opensense.app.vehicle.VehicleHub
import org.opensense.core.alerts.CarAlerts
import org.opensense.core.garage.WarningPreferences
import org.opensense.core.session.VehicleLink

/** The car on the home screen: range, the most serious warning, and how old the readings are. */
class CarWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)
    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val name = ComponentName(context, CarWidget::class.java)
            if (manager.getAppWidgetIds(name).isEmpty()) return
            val hub = VehicleHub.get(context); val seen = hub.memory.seen.value
            val live = hub.connection.state.value.link == VehicleLink.ACTIVE
            val views = RemoteViews(context.packageName, R.layout.widget_car)
            views.setTextViewText(R.id.range, seen?.vehicle?.range?.toString() ?: "—")
            val alert = seen?.let { CarAlerts.of(it.vehicle, WarningPreferences(doors = live), hub.store.pressureUnit).firstOrNull() }
            views.setTextViewText(R.id.alert, alert?.title.orEmpty()); views.setViewVisibility(R.id.alert, if (alert == null) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.age, when { seen == null -> "Connect to your car once"; live -> "Connected"
                else -> DateUtils.getRelativeTimeSpanString(seen.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) })
            views.setOnClickPendingIntent(R.id.widget, Notices.open(context, alert?.let { "warnings" } ?: "car"))
            manager.updateAppWidget(name, views)
        }
    }
}
