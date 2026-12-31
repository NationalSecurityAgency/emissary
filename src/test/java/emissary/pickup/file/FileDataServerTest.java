package emissary.pickup.file;

import emissary.core.EmissaryException;
import emissary.test.core.junit5.UnitTest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileDataServerTest extends UnitTest {

    private static final int PASSES = 3;
    private static final long POLLING_INTERVAL = 50;

    @TempDir
    Path tempDir;

    private Path input;
    private Path hold;
    private Path error;
    private FilePickUpPlace parent;

    @BeforeEach
    void createAreas() throws IOException {
        input = Files.createDirectory(tempDir.resolve("input"));
        hold = Files.createDirectory(tempDir.resolve("hold"));
        error = tempDir.resolve("error");
        parent = mock(FilePickUpPlace.class);
        when(parent.getErrorArea()).thenReturn(error.toString());
    }

    @Test
    void testRejectedEntryIsNotProcessed() throws IOException, EmissaryException, InterruptedException {
        Files.createDirectory(error);
        Files.createDirectory(input.resolve("directory"));

        runPasses();

        assertTrue(Files.isDirectory(error.resolve("directory")));
        verify(parent, never()).processDataFile(any(File.class));
    }

    @Test
    void testRejectedEntryThatCannotBeMovedIsNotProcessed() throws IOException, EmissaryException, InterruptedException {
        // there is no error area, so the directory stays in the input area and is seen on every pass
        Files.createDirectory(input.resolve("directory"));
        Files.writeString(input.resolve("ordinary.txt"), "data");

        runPasses();

        assertTrue(Files.isDirectory(input.resolve("directory")));
        verify(parent).processDataFile(any(File.class));
        verify(parent).processDataFile(hold.resolve("ordinary.txt").toFile());
    }

    @Test
    void testOrdinaryFileIsProcessed() throws IOException, EmissaryException, InterruptedException {
        Files.writeString(input.resolve("ordinary.txt"), "data");

        runPasses();

        assertTrue(Files.isRegularFile(hold.resolve("ordinary.txt")));
        verify(parent).processDataFile(hold.resolve("ordinary.txt").toFile());
    }

    /**
     * Run the server for a fixed number of passes over the input area
     */
    private void runPasses() throws InterruptedException {
        FileDataServer server = new FileDataServer(input.toString(), parent, POLLING_INTERVAL);
        AtomicInteger passes = new AtomicInteger();
        // the in process area is looked up once at the start of each pass
        when(parent.getInProcessArea()).thenAnswer(invocation -> {
            if (passes.incrementAndGet() == PASSES) {
                server.shutdown();
            }
            return hold.toString();
        });

        server.start();
        server.join(TimeUnit.SECONDS.toMillis(30));
        assertFalse(server.isAlive());
    }
}
