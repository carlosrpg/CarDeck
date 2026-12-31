package com.carlosrpg.cardeck.window

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class TasksTest {
    /** Cut from the report of an Android 11 emulator. */
    private val dump = """
        |ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
        |Display #0 (activities from top to bottom):
        |  Stack #1000620: type=standard mode=freeform
        |    * Task{59ae0d3 #1000620 visible=true type=standard mode=freeform translucent=false I=com.example.video/.Main U=10 StackId=1000620 sz=2}
        |      mBounds=Rect(188, 778 - 1418, 1449)
        |      mActivityComponent=com.example.video/.Main
        |      * Hist #1: ActivityRecord{a8a3362 u10 com.example.login/.Login t1000620}
        |          mActivityComponent=com.example.login/.Login
        |          app=ProcessRecord{8e24e44 1741:com.example.login/u10a193}
        |    * Task{86612c3 #1000616 visible=false type=standard mode=freeform translucent=true A=1010221:com.example.map U=10 StackId=1000616 sz=1}
        |      mActivityComponent=com.example.map/com.example.Car${'$'}Home
        |          app=null
        |    * Task{2bcf100 #1000006 visible=false type=home mode=fullscreen translucent=true A=10155:com.example.home U=0 StackId=1 sz=1}
        |      mActivityComponent=com.example.home/.Home
        |Display #2 (activities from top to bottom):
        |    * Task{1bcf100 #1000005 visible=true type=standard mode=fullscreen translucent=false A=1010221:com.example.map U=10 StackId=5 sz=1}
        |      mActivityComponent=com.example.map/.Cluster
    """.trimMargin()

    @Test
    fun `tasks of this user, topmost first, by the app that owns each, with their display`() {
        assertThat(tasksFrom(dump, userId = 10))
            .containsExactly(
                AppTask(1000620, "com.example.video", 0, alive = true),
                AppTask(1000616, "com.example.map", 0), AppTask(1000005, "com.example.map", 2),
            ).inOrder()
    }

    /** As a report of an Android 15 emulator has them: no line of the task itself names its app, and the process is before that name. */
    @Test
    fun `in the report of Android 15 an app in memory is alive too`() {
        val dump = """
            |Display #0 (activities from top to bottom):
            |  * Task{671a85b #1001019 type=standard A=1010258:com.example.map U=10 visible=true mode=freeform translucent=false sz=1}
            |    * Hist  #0: ActivityRecord{9d9b6a u10 com.example.map/.Main t1001019}
            |      packageName=com.example.map processName=com.example.map
            |      app=ProcessRecord{b4e50fe 8732:com.example.map/u10a258}
            |      mActivityComponent=com.example.map/.Main
            |  * Task{86612c3 #1000616 type=standard A=1010221:com.example.video U=10 visible=false mode=freeform translucent=true sz=1}
            |    * Hist  #0: ActivityRecord{a8a3362 u10 com.example.video/.Main t1000616}
            |      app=null
            |      mActivityComponent=com.example.video/.Main
        """.trimMargin()
        assertThat(tasksFrom(dump, userId = 10))
            .containsExactly(AppTask(1001019, "com.example.map", 0, alive = true), AppTask(1000616, "com.example.video", 0)).inOrder()
    }

    @Test
    fun `another text gives nothing`() {
        assertThat(tasksFrom("Permission Denial: can't dump ActivityManager", userId = 10)).isEmpty()
        assertThat(tasksFrom("", userId = 10)).isEmpty()
    }
}
