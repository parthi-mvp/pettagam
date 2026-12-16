package com.pettagam.app.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastEmojiTest {
  @Test fun picksTheLastEmojiWithItsParts() {
    assertNull(lastEmoji("abc"))
    assertEquals("🎂", lastEmoji("🐶🎂"))
    assertEquals("👍🏽", lastEmoji("x 👍🏽"))
    assertEquals("❤️", lastEmoji("❤️"))
    assertEquals("👨‍👩‍👧", lastEmoji("hi 🐶 👨‍👩‍👧"))
  }
}
