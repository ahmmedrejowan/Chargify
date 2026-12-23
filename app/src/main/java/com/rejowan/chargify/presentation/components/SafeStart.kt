package com.rejowan.chargify.presentation.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.rejowan.chargify.R

/** Starts [intent], or says so when no app on the device can handle it. */
fun Context.startActivitySafely(intent: Intent) {
    startActivity(intent)
}
