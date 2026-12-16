package com.pettagam.app.sms

import org.junit.Assert.assertEquals
import org.junit.Test

/** Values computed by the Expo app's src/sms/parser.ts: imports from both apps must dedupe against each other. */
class SmsHashTest {
  @Test fun hashesMatchTheExpoApp() {
    assertEquals(
      "7994960b",
      smsHash(RawSms(address = "AD-HDFCBK", date = 1762000000000, body = "Rs.450.00 debited from A/c XX1234 on 02-11-26 to VPA swiggy@icici. UPI Ref 123456. Avl Bal Rs 10,234.50 -HDFC Bank")),
    )
    // JS whitespace (NBSP, em space, newlines) and UTF-16 units (Tamil) are treated as JS does.
    val b = RawSms(address = "VM-SBIINB", date = 1762000012345, body = "  Dear Customer, Rs 500 debited\n\nவணக்கம் ₹ 1,000 credited   ")
    assertEquals("e1e5ea24", smsHash(b))
    assertEquals("e1e5ea24", parseSms(b)!!.hash)
  }

  @Test fun redactsLikeTheExpoApp() {
    assertEquals(
      "Dear customer, Rs.450.00 debited from A/c XX#### to VPA ****@okaxis Ref #########. Avl Bal Rs ####",
      redactSms("Dear RAVI KUMAR, Rs.450.00 debited from A/c XX1234 to VPA ravi.k@okaxis Ref 123456789012. Avl Bal Rs 10,234.50"),
    )
  }
}
