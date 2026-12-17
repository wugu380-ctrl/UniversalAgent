package ai.universal.agent.net

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DeviceLoopTest {
    private val executed = mutableListOf<String>()
    private var extended = false
    private val loop = ToolLoop(setOf("ordinary", "device"), setOf("device"), { extended }) { name, _ ->
        executed.add(name)
        "ok"
    }

    private fun run(rounds: Int, vararg tools: String) = runBlocking {
        var n = 0
        loop.run<Unit>({}) { emit, _ ->
            if (++n > rounds) {
                emit("finished")
                ModelStep(emptyList(), Unit)
            } else ModelStep(tools.mapIndexed { index, name -> FunctionCall("$n-$index", name, "{}") }, Unit)
        }
    }

    @Test fun noSideEffectsWhenBatchContainsASingleStepTool() {
        assertThrows(ModelError::class.java) { run(1, "ordinary", "device") }
        assertThrows(ModelError::class.java) { run(1, "device", "device") }
        assertTrue(executed.isEmpty())
    }

    @Test fun justAdvertisingDeviceToolsDoesNotRaiseTheBudget() {
        assertThrows(ModelError::class.java) { run(5, "ordinary") }
        assertEquals(4, executed.size)
    }

    @Test fun authorizedTasksCanVerifyMultipleActionsButCannotRunIndefinitely() {
        extended = true
        assertEquals("finished", run(10, "device"))
        executed.clear()
        assertThrows(ModelError::class.java) { run(11, "device") }
        assertEquals(10, executed.size)
        executed.clear()
        assertThrows(ModelError::class.java) { run(8, "ordinary", "ordinary") }
        assertEquals(14, executed.size)
    }
}
