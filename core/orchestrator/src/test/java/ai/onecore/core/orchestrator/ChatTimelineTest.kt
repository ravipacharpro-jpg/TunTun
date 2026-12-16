package ai.onecore.core.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTimelineTest {
    @Test
    fun segmentsPreserveInterleavedOrderAndDiff() {
        val step1 = AgentStep(id = "s1", title = "Bash", detail = "ls", state = TaskStepState.COMPLETED)
        val step2 = AgentStep(
            id = "s2",
            title = "Edit",
            detail = "Main.kt",
            state = TaskStepState.COMPLETED,
            diff = "+val x = 1\n-val x = 0",
        )
        val msg = ChatMessage(
            id = "m1",
            isUser = false,
            agent = AgentKind.OPENCODE,
            text = "First reply\n\nSecond reply",
            steps = listOf(step1, step2),
            segments = listOf(
                ChatSegment.Steps(listOf(step1)),
                ChatSegment.Text("First reply"),
                ChatSegment.Steps(listOf(step2)),
                ChatSegment.Text("Second reply"),
            ),
        )
        assertEquals(4, msg.segments.size)
        assertTrue(msg.segments[0] is ChatSegment.Steps)
        assertEquals("First reply", (msg.segments[1] as ChatSegment.Text).text)
        assertEquals("+val x = 1\n-val x = 0", (msg.segments[2] as ChatSegment.Steps).steps.first().diff)
        assertEquals("Second reply", (msg.segments[3] as ChatSegment.Text).text)
    }

    @Test
    fun pendingPermissionCarriesResources() {
        val perm = PendingPermission(
            sessionId = "sess-1",
            permissionId = "perm-1",
            action = "bash",
            resources = listOf("rm -rf build"),
            toolCallId = "tool-9",
        )
        assertEquals("perm-1", perm.permissionId)
        assertEquals(listOf("rm -rf build"), perm.resources)
    }
}
