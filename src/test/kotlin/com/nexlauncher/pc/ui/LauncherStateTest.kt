package com.nexlauncher.pc.ui

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.mc.InstallReport
import com.nexlauncher.pc.util.LauncherPaths
import org.junit.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LauncherStateTest {

    private fun state(): LauncherState {
        val home = Files.createTempDirectory("nex-ui-test")
        return LauncherState(LauncherPaths(home))
    }

    private fun outcome(name: String = "1.21.4") = LauncherState.InstallOutcome(
        versionId = name,
        minecraftVersion = name,
        loader = null,
        loaderVersion = null,
        report = InstallReport(1, 0, 1024, 1.0, emptyList())
    )

    @Test
    fun `suggested instance name avoids an existing instance`() {
        val state = state()
        assertEquals("1.21.4", state.suggestInstanceName("1.21.4"))
        state.instances.save(Instance(name = "1.21.4", versionId = "1.21.4"))
        assertEquals("1.21.4-2", state.suggestInstanceName("1.21.4"))
        state.instances.save(Instance(name = "1.21.4-2", versionId = "1.21.4"))
        assertEquals("1.21.4-3", state.suggestInstanceName("1.21.4"))
    }

    @Test
    fun `creating an instance stores it and selects it`() {
        val state = state()
        val created = state.createInstance("Survival", outcome())
        assertEquals("Survival", created.name)
        assertEquals("Survival", state.currentInstance()?.name)
        assertNotNull(state.instanceList().firstOrNull { it.name == "Survival" })
    }

    @Test
    fun `a duplicate instance name is rejected`() {
        val state = state()
        state.createInstance("Survival", outcome())
        val error = runCatching { state.createInstance("Survival", outcome()) }.exceptionOrNull()
        assertTrue(error is IllegalStateException, "expected a clear error, got $error")
    }

    @Test
    fun `number stepper clamps to its bounds`() {
        val stepper = NumberStepper(4096, 512, 8192, 512)
        assertEquals(4096, stepper.amount)
        stepper.amount = 99
        assertEquals(512, stepper.amount)
        stepper.amount = 99999
        assertEquals(8192, stepper.amount)
    }
}
