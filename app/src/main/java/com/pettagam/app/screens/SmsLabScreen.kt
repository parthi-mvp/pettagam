package com.pettagam.app.screens

import androidx.compose.runtime.Composable
import com.pettagam.app.components.SmsLab
import com.pettagam.app.nav.Params
import com.pettagam.app.ui.Screen

/** Developer: what the app suggests (category, tags, AI) for one pasted or picked SMS. Dev builds only (More → Developer). */
@Composable
fun SmsLabScreen(p: Params) {
  Screen { SmsLab() }
}
