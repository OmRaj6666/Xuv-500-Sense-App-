package org.opensense.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import org.opensense.app.media.StreamingBridge
import org.opensense.app.ui.XuvApp

class MainActivity : ComponentActivity() {
    private val model: OpenSenseViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) follow(intent)
        enableEdgeToEdge()
        setContent { XuvApp(model) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); follow(intent) }
    /** Only names of screens are accepted, so an intent can never do more than open one. */
    private fun follow(intent: Intent) { intent.getStringExtra("route")?.let { model.routeRequest.value = it } }
    override fun onStart() { super.onStart(); model.hub.lookForCar(); StreamingBridge.refresh(this) }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) model.background() }
}
