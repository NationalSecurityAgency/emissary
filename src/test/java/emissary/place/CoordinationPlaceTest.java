package emissary.place;

import emissary.admin.PlaceStarter;
import emissary.config.ConfigUtil;
import emissary.config.Configurator;
import emissary.config.ServiceConfigGuide;
import emissary.core.DataObjectFactory;
import emissary.core.EmissaryException;
import emissary.core.IBaseDataObject;
import emissary.core.MobileAgent;
import emissary.core.Namespace;
import emissary.core.ResourceWatcher;
import emissary.directory.EmissaryNode;
import emissary.place.sample.DevNullPlace;
import emissary.server.EmissaryServer;
import emissary.test.core.junit5.UnitTest;

import jakarta.annotation.Nullable;
import org.apache.commons.collections4.CollectionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static emissary.core.constants.Configurations.COORDINATION_BATCH_PROCESSING;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CoordinationPlaceTest extends UnitTest {

    CoordinationPlace place;
    IServiceProviderPlace mockCoordPlace;

    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();

        place = new CoordinationPlace("emissary.place.CoordinationPlace.cfg");

        mockCoordPlace = mock(IServiceProviderPlace.class);
        place.placeRefs = Collections.singletonList(mockCoordPlace);

        Namespace.bind("ResourceWatcher", mock(ResourceWatcher.class));
        Namespace.bind(Thread.currentThread().getName(), mock(MobileAgent.class));
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        Namespace.unbind("ResourceWatcher");
        Namespace.unbind(Thread.currentThread().getName());
        CoordinationPlace.failedCoordPlaceCreation.clear();
        super.tearDown();
    }

    @Test
    void shouldContinue() {
        // test the default behavior
        assertTrue(place.shouldContinue(mock(IBaseDataObject.class), mock(IServiceProviderPlace.class)));
    }

    @Test
    void shouldSkip() {
        // test the default behavior
        assertFalse(place.shouldSkip(mock(IBaseDataObject.class), mock(IServiceProviderPlace.class)));
    }

    @Test
    void process() throws Exception {
        IBaseDataObject ibdo = DataObjectFactory.getInstance("testing this".getBytes(UTF_8), "test_file", "text");
        place.process(ibdo);
        assertTrue(ibdo.getAllCurrentForms().contains("TESTCOORDINATE"));
    }

    @Test
    void processHeavyDuty() throws Exception {
        when(mockCoordPlace.agentProcessHeavyDuty(Mockito.any(IBaseDataObject.class))).thenReturn(
                Collections.singletonList(DataObjectFactory.getInstance("child testing this".getBytes(UTF_8), "test_file", "text")));

        IBaseDataObject ibdo = DataObjectFactory.getInstance("testing this".getBytes(UTF_8), "test_file", "text");
        List<IBaseDataObject> sprouts = place.processHeavyDuty(ibdo);
        assertTrue(CollectionUtils.isNotEmpty(sprouts) && sprouts.size() == 1);
        assertTrue(ibdo.getAllCurrentForms().contains("TESTCOORDINATE"));
    }

    @Test
    void batchProcessingRetainsSproutsPerPayloadAndUpdatesChildCounts() throws Exception {
        IBaseDataObject firstPayload = DataObjectFactory.getInstance("first".getBytes(UTF_8), "first.txt", "text");
        IBaseDataObject secondPayload = DataObjectFactory.getInstance("second".getBytes(UTF_8), "second.txt", "text");
        IBaseDataObject firstSprout = DataObjectFactory.getInstance("first child".getBytes(UTF_8), "first-child.txt", "text");
        IBaseDataObject secondSproutA = DataObjectFactory.getInstance("second child a".getBytes(UTF_8), "second-child-a.txt", "text");
        IBaseDataObject secondSproutB = DataObjectFactory.getInstance("second child b".getBytes(UTF_8), "second-child-b.txt", "text");
        List<IBaseDataObject> payloads = List.of(firstPayload, secondPayload);
        List<List<IBaseDataObject>> expectedSprouts = List.of(List.of(firstSprout), List.of(secondSproutA, secondSproutB));

        when(mockCoordPlace.isBatchProcessingEnabled()).thenReturn(true);
        when(mockCoordPlace.agentProcessHeavyDutyBatch(Mockito.anyList())).thenReturn(expectedSprouts);
        configureBatchCoordination(place, true);
        place.placeRefs = Collections.singletonList(mockCoordPlace);

        List<IBaseDataObject> sprouts = place.agentProcessHeavyDuty(payloads);

        assertEquals(List.of(firstSprout, secondSproutA, secondSproutB), sprouts);
        assertEquals(1, firstPayload.getNumChildren());
        assertEquals(2, secondPayload.getNumChildren());
        assertTrue(firstPayload.getAllCurrentForms().contains("TESTCOORDINATE"));
        assertTrue(secondPayload.getAllCurrentForms().contains("TESTCOORDINATE"));
        verify(mockCoordPlace).agentProcessHeavyDutyBatch(payloads);
        verify(mockCoordPlace, never()).agentProcessHeavyDuty(Mockito.any(IBaseDataObject.class));
    }

    @Test
    void batchProcessingFallsBackToScalarCallsForPlacesThatDoNotOptIn() throws Exception {
        IBaseDataObject firstPayload = DataObjectFactory.getInstance("first".getBytes(UTF_8), "first.txt", "text");
        IBaseDataObject secondPayload = DataObjectFactory.getInstance("second".getBytes(UTF_8), "second.txt", "text");
        IBaseDataObject firstSprout = DataObjectFactory.getInstance("first child".getBytes(UTF_8), "first-child.txt", "text");
        IBaseDataObject secondSprout = DataObjectFactory.getInstance("second child".getBytes(UTF_8), "second-child.txt", "text");
        when(mockCoordPlace.agentProcessHeavyDuty(firstPayload)).thenReturn(List.of(firstSprout));
        when(mockCoordPlace.agentProcessHeavyDuty(secondPayload)).thenReturn(List.of(secondSprout));

        List<List<IBaseDataObject>> results = place.processHeavyDutyBatch(List.of(firstPayload, secondPayload));

        assertEquals(2, results.size());
        assertSame(firstSprout, results.get(0).getFirst());
        assertSame(secondSprout, results.get(1).getFirst());
        verify(mockCoordPlace).agentProcessHeavyDuty(firstPayload);
        verify(mockCoordPlace).agentProcessHeavyDuty(secondPayload);
        verify(mockCoordPlace, never()).agentProcessHeavyDutyBatch(Mockito.anyList());
    }

    @Test
    void batchProcessingKeepsConfiguredPlaceOrder() throws Exception {
        IServiceProviderPlace firstPlace = mock(IServiceProviderPlace.class);
        IServiceProviderPlace secondPlace = mock(IServiceProviderPlace.class);
        when(firstPlace.isBatchProcessingEnabled()).thenReturn(true);
        when(secondPlace.isBatchProcessingEnabled()).thenReturn(true);
        List<String> events = new ArrayList<>();
        when(firstPlace.agentProcessHeavyDutyBatch(Mockito.anyList())).thenAnswer(invocation -> {
            List<IBaseDataObject> payloads = invocation.getArgument(0);
            payloads.forEach(payload -> {
                events.add("first:" + payload.getParameterAsString("ORDER_ID"));
                payload.pushCurrentForm("FIRST_STAGE");
            });
            return List.of(List.of(), List.of());
        });
        when(secondPlace.agentProcessHeavyDutyBatch(Mockito.anyList())).thenAnswer(invocation -> {
            List<IBaseDataObject> payloads = invocation.getArgument(0);
            payloads.forEach(payload -> {
                events.add("second:" + payload.getParameterAsString("ORDER_ID"));
                assertEquals("FIRST_STAGE", payload.currentForm());
            });
            return List.of(List.of(), List.of());
        });
        configureBatchCoordination(place, true);
        place.placeRefs = List.of(firstPlace, secondPlace);
        List<IBaseDataObject> payloads = List.of(
                DataObjectFactory.getInstance("first".getBytes(UTF_8), "first.txt", "text"),
                DataObjectFactory.getInstance("second".getBytes(UTF_8), "second.txt", "text"));
        payloads.get(0).setParameter("ORDER_ID", "first");
        payloads.get(1).setParameter("ORDER_ID", "second");

        place.processHeavyDutyBatch(payloads);

        assertEquals(List.of("first:first", "first:second", "second:first", "second:second"), events);
        InOrder order = inOrder(firstPlace, secondPlace);
        order.verify(firstPlace).agentProcessHeavyDutyBatch(Mockito.anyList());
        order.verify(secondPlace).agentProcessHeavyDutyBatch(Mockito.anyList());
    }

    @Test
    void batchExceptionHandlerCanAllowFollowingPlacesToRun() throws Exception {
        CoordinationPlace continuingPlace = new CoordinationPlace("emissary.place.CoordinationPlace.cfg") {
            @Override
            protected boolean handlePlaceException(IServiceProviderPlace failedPlace, boolean hd, Exception ex) {
                return false;
            }
        };
        IServiceProviderPlace failingPlace = mock(IServiceProviderPlace.class);
        IServiceProviderPlace followingPlace = mock(IServiceProviderPlace.class);
        when(failingPlace.isBatchProcessingEnabled()).thenReturn(true);
        when(followingPlace.isBatchProcessingEnabled()).thenReturn(true);
        when(failingPlace.agentProcessHeavyDutyBatch(Mockito.anyList())).thenThrow(new IOException("expected test failure"));
        when(followingPlace.agentProcessHeavyDutyBatch(Mockito.anyList())).thenReturn(List.of(List.of(), List.of()));
        configureBatchCoordination(continuingPlace, true);
        continuingPlace.placeRefs = List.of(failingPlace, followingPlace);
        List<IBaseDataObject> payloads = List.of(
                DataObjectFactory.getInstance("first".getBytes(UTF_8), "first.txt", "text"),
                DataObjectFactory.getInstance("second".getBytes(UTF_8), "second.txt", "text"));

        continuingPlace.processHeavyDutyBatch(payloads);

        verify(followingPlace).agentProcessHeavyDutyBatch(Mockito.anyList());
    }

    @Test
    void coordinatorDefaultsToPerPayloadEndToEndOrderingEvenWhenChildSupportsBatching() throws Exception {
        IServiceProviderPlace firstPlace = mock(IServiceProviderPlace.class);
        IServiceProviderPlace secondPlace = mock(IServiceProviderPlace.class);
        when(firstPlace.isBatchProcessingEnabled()).thenReturn(true);
        when(secondPlace.isBatchProcessingEnabled()).thenReturn(true);
        List<String> events = new ArrayList<>();
        when(firstPlace.agentProcessHeavyDuty(Mockito.any(IBaseDataObject.class))).thenAnswer(invocation -> {
            IBaseDataObject payload = invocation.getArgument(0);
            events.add("first:" + payload.getParameterAsString("ORDER_ID"));
            return List.of();
        });
        when(secondPlace.agentProcessHeavyDuty(Mockito.any(IBaseDataObject.class))).thenAnswer(invocation -> {
            IBaseDataObject payload = invocation.getArgument(0);
            events.add("second:" + payload.getParameterAsString("ORDER_ID"));
            return List.of();
        });
        place.placeRefs = List.of(firstPlace, secondPlace);
        List<IBaseDataObject> payloads = List.of(
                DataObjectFactory.getInstance("first".getBytes(UTF_8), "first.txt", "text"),
                DataObjectFactory.getInstance("second".getBytes(UTF_8), "second.txt", "text"));
        payloads.get(0).setParameter("ORDER_ID", "first");
        payloads.get(1).setParameter("ORDER_ID", "second");

        assertFalse(place.isBatchProcessingEnabled());
        place.agentProcessHeavyDuty(payloads);

        assertEquals(List.of("first:first", "second:first", "first:second", "second:second"), events);
        verify(firstPlace, Mockito.times(2)).agentProcessHeavyDuty(Mockito.any(IBaseDataObject.class));
        verify(secondPlace, Mockito.times(2)).agentProcessHeavyDuty(Mockito.any(IBaseDataObject.class));
        verify(firstPlace, never()).agentProcessHeavyDutyBatch(Mockito.anyList());
        verify(secondPlace, never()).agentProcessHeavyDutyBatch(Mockito.anyList());
    }

    @Test
    void coordinatorBatchingRequiresExplicitConfigurationAndAnOptedInChild() {
        when(mockCoordPlace.isBatchProcessingEnabled()).thenReturn(true);
        place.placeRefs = Collections.singletonList(mockCoordPlace);
        assertFalse(place.isBatchProcessingEnabled());

        configureBatchCoordination(place, true);
        place.placeRefs = Collections.singletonList(mockCoordPlace);
        assertTrue(place.isBatchProcessingEnabled());

        when(mockCoordPlace.isBatchProcessingEnabled()).thenReturn(false);
        assertFalse(place.isBatchProcessingEnabled());
    }

    private static void configureBatchCoordination(CoordinationPlace coordinationPlace, boolean enabled) {
        Configurator config = new ServiceConfigGuide();
        config.addEntry(COORDINATION_BATCH_PROCESSING, Boolean.toString(enabled));
        if (coordinationPlace.outputForm != null) {
            config.addEntry("OUTPUT_FORM", coordinationPlace.outputForm);
        }
        config.addEntry("PUSH_OUTPUT_FORM", Boolean.toString(coordinationPlace.pushForm));
        config.addEntry("UPDATE_TRANSFORM_HISTORY", Boolean.toString(coordinationPlace.updateTransformHistory));
        coordinationPlace.configG = config;
        coordinationPlace.configurePlace();
    }

    @Test
    void testPlaceReferenceOrder() throws IOException {
        place.configG = ConfigUtil.getConfigInfo(CoordinationPlaceTest.class);
        place.configurePlace();

        List<String> expectedRefs = List.of(
                "emissary.place.sample.CachePlace",
                "emissary.place.sample.ToLowerPlace",
                "emissary.place.sample.ToUpperPlace");

        List<String> actualRefs = place.placeRefs.stream()
                .map(IServiceProviderPlace::getPlaceName)
                .collect(Collectors.toList());

        assertEquals(expectedRefs, actualRefs);
    }

    @Test
    void testPlaceReferenceOrderWithFlavor() throws EmissaryException, IOException {
        String originalFlavor = System.getProperty(ConfigUtil.CONFIG_FLAVOR_PROPERTY);

        try {
            System.setProperty(ConfigUtil.CONFIG_FLAVOR_PROPERTY, String.join(",", originalFlavor, "FLAVORTEST"));
            ConfigUtil.initialize();

            place.configG = ConfigUtil.getConfigInfo(CoordinationPlaceTest.class);
            place.configurePlace();

            List<String> expectedRefs = List.of(
                    "emissary.place.sample.ToLowerPlace",
                    "emissary.place.sample.ToUpperPlace",
                    "emissary.place.sample.RefreshablePlace");

            List<String> actualRefs = place.placeRefs.stream()
                    .map(IServiceProviderPlace::getPlaceName)
                    .collect(Collectors.toList());

            assertEquals(expectedRefs, actualRefs);

        } finally {
            System.setProperty(ConfigUtil.CONFIG_FLAVOR_PROPERTY, originalFlavor);
            ConfigUtil.initialize();
        }
    }

    @Test
    void testFailedCoordinationPlace() {
        // add coordination place that does not exist
        place.configG.addEntry("SERVICE_COORDINATION", "fakePlace");
        place.configurePlace();

        // verify place was not started/created
        assertTrue(place.placeRefs.isEmpty());
        // verify coordination place failed, and thus was added to failedCoordPlaceCreation set
        assertEquals(1, CoordinationPlace.getFailedCoordinationPlaces().size());

        place.configG.removeEntry("SERVICE_COORDINATION", "fakePlace");
    }

    @Test
    void testStrictStartupModeUsesServerNode() {
        String originalStrict = System.getProperty(EmissaryNode.STRICT_STARTUP_MODE);
        try {
            System.setProperty(EmissaryNode.STRICT_STARTUP_MODE, "false");
            try (MockedStatic<EmissaryServer> ignored = mockServerNode(true)) {
                assertTrue(place.isStrictStartupMode());
            }

            // a stale system property must not override the node
            System.setProperty(EmissaryNode.STRICT_STARTUP_MODE, "true");
            try (MockedStatic<EmissaryServer> ignored = mockServerNode(false)) {
                assertFalse(place.isStrictStartupMode());
            }
        } finally {
            restoreStrictProperty(originalStrict);
        }
    }

    @Test
    void testStrictStartupModeWithoutServer() {
        String originalStrict = System.getProperty(EmissaryNode.STRICT_STARTUP_MODE);
        try (MockedStatic<EmissaryServer> server = Mockito.mockStatic(EmissaryServer.class)) {
            System.setProperty(EmissaryNode.STRICT_STARTUP_MODE, "true");
            server.when(EmissaryServer::isInitialized).thenReturn(false);
            assertFalse(place.isStrictStartupMode());
        } finally {
            restoreStrictProperty(originalStrict);
        }
    }

    @Test
    void testMissingInventoryEntryStrictNode() {
        try (MockedStatic<EmissaryServer> ignored = mockServerNode(true);
                MockedStatic<PlaceStarter> starter = mockCreatePlace()) {
            place.configG.addEntry("SERVICE_COORDINATION", MISSING_PLACE);
            place.configurePlace();

            // strict lookup fails before any place is created, so no DevNullPlace stands in for it
            starter.verify(() -> PlaceStarter.createPlace(endsWith("/" + MISSING_PLACE), nullable(InputStream.class), anyString(),
                    nullable(String.class)), never());
            assertTrue(place.placeRefs.isEmpty());
            assertEquals(1, CoordinationPlace.getFailedCoordinationPlaces().size());
        } finally {
            place.configG.removeEntry("SERVICE_COORDINATION", MISSING_PLACE);
        }
    }

    @Test
    void testMissingInventoryEntryNonStrictNodeIgnoresStaleProperty() {
        String originalStrict = System.getProperty(EmissaryNode.STRICT_STARTUP_MODE);
        try (MockedStatic<EmissaryServer> ignored = mockServerNode(false);
                MockedStatic<PlaceStarter> starter = mockCreatePlace()) {
            System.setProperty(EmissaryNode.STRICT_STARTUP_MODE, "true");
            place.configG.addEntry("SERVICE_COORDINATION", MISSING_PLACE);
            place.configurePlace();

            // non-strict node falls back to the default class
            starter.verify(() -> PlaceStarter.createPlace(endsWith("/" + MISSING_PLACE), nullable(InputStream.class),
                    eq(DevNullPlace.class.getName()), nullable(String.class)));
        } finally {
            place.configG.removeEntry("SERVICE_COORDINATION", MISSING_PLACE);
            restoreStrictProperty(originalStrict);
        }
    }

    private static final String MISSING_PLACE = "NoSuchInventoryEntryPlace";

    private static MockedStatic<EmissaryServer> mockServerNode(boolean strict) {
        EmissaryNode node = new EmissaryNode();
        node.setStrictStartupMode(strict);
        EmissaryServer server = mock(EmissaryServer.class);
        when(server.getNode()).thenReturn(node);
        MockedStatic<EmissaryServer> mocked = Mockito.mockStatic(EmissaryServer.class);
        mocked.when(EmissaryServer::isInitialized).thenReturn(true);
        mocked.when(EmissaryServer::getInstance).thenReturn(server);
        return mocked;
    }

    /** Use the real class lookup but don't actually create places */
    private static MockedStatic<PlaceStarter> mockCreatePlace() {
        MockedStatic<PlaceStarter> mocked = Mockito.mockStatic(PlaceStarter.class, Mockito.CALLS_REAL_METHODS);
        mocked.when(() -> PlaceStarter.createPlace(anyString(), nullable(InputStream.class), anyString(), nullable(String.class))).thenReturn(null);
        return mocked;
    }

    private static void restoreStrictProperty(@Nullable String original) {
        if (original == null) {
            System.clearProperty(EmissaryNode.STRICT_STARTUP_MODE);
        } else {
            System.setProperty(EmissaryNode.STRICT_STARTUP_MODE, original);
        }
    }
}
