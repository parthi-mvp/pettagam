package com.pettagam.app.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pettagam.app.nav.Params
import com.pettagam.app.nav.router
import com.pettagam.app.ui.Card
import com.pettagam.app.ui.Divider
import com.pettagam.app.ui.ListRow
import com.pettagam.app.ui.Screen
import com.pettagam.app.ui.Text
import com.pettagam.app.ui.Variant

/** Developer tools (dev builds only, More → Developer): one menu, so new testing tools get a row here. */
@Composable
fun DeveloperScreen(p: Params) {
  Screen {
    Card(padded = false, gap = 0.dp) {
      Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
        ListRow("New-SMS card", icon = "sms", subtitle = "Fire the pop-up card or notification with a sample SMS", onPress = { router.push("/settings/sms-card-test") })
        Divider()
        ListRow("SMS tester", icon = "sms", subtitle = "Paste or pick an SMS, see everything the import decides", onPress = { router.push("/settings/sms-lab") })
      }
    }
    Text("Only in development builds. Nothing here is shown in the released app.", variant = Variant.Caption)
  }
}
