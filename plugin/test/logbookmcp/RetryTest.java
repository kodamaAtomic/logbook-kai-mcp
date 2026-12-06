package logbookmcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ConcurrentModificationException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;

import logbookmcp.mcp.McpHandler;
import logbookmcp.tool.Json;

class RetryTest {

    @Test
    void concurrentModificationIsRetried() {
        AtomicInteger calls = new AtomicInteger();
        JsonNode r = SnapshotServer.retry(() -> {
            if (calls.incrementAndGet() < 3) {
                // Jackson は変換中の例外を IllegalArgumentException に包む
                throw new IllegalArgumentException(new ConcurrentModificationException());
            }
            return Json.obj("ok", true);
        });
        assertEquals(3, calls.get());
        assertEquals(true, r.get("ok").asBoolean());
    }

    @Test
    void concurrentModificationEveryTimeIsBusy() {
        assertThrows(McpHandler.Busy.class, () -> SnapshotServer.retry(() -> {
            throw new ConcurrentModificationException();
        }));
    }

    @Test
    void otherErrorsAreNotRetried() {
        AtomicInteger calls = new AtomicInteger();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> SnapshotServer.retry(() -> {
            calls.incrementAndGet();
            throw new IllegalStateException("broken");
        }));
        assertEquals("broken", e.getMessage());
        assertEquals(1, calls.get());
    }
}
