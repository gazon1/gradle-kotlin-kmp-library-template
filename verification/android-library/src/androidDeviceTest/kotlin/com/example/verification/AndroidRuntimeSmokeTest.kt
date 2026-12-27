package com.example.verification

import android.os.Build
import android.os.Process
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidRuntimeSmokeTest {
    @Test
    fun libraryRunsInsideAndroidRuntime() {
        assertTrue("Android SDK level must meet the library minimum", Build.VERSION.SDK_INT >= 26)
        assertTrue("Android framework must report the running process ID", Process.myPid() > 0)
        assertEquals(26, androidProfileProbe())
    }
}
