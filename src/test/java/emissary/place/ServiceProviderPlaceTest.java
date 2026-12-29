package emissary.place;

import emissary.config.ConfigUtil;
import emissary.config.Configurator;
import emissary.config.ServiceConfigGuide;
import emissary.core.BaseDataObject;
import emissary.core.DataObjectFactory;
import emissary.core.EmissaryException;
import emissary.core.Form;
import emissary.core.HDMobileAgent;
import emissary.core.IBaseDataObject;
import emissary.core.Namespace;
import emissary.core.NamespaceException;
import emissary.directory.DirectoryEntry;
import emissary.directory.KeyManipulator;
import emissary.log.MDCConstants;
import emissary.test.core.junit5.UnitTest;

import jakarta.annotation.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static emissary.core.constants.Configurations.PLACE_HD_PROCESSING_THREADS;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ServiceProviderPlaceTest extends UnitTest {
    @Nullable
    private IServiceProviderPlace place = null;

    private static final byte[] configData = """
            PLACE_NAME = "PlaceTest"
            SERVICE_NAME = "TEST_SERVICE_NAME"
            SERVICE_TYPE = "ANALYZE"
            SERVICE_DESCRIPTION = "test place"
            SERVICE_COST = 60
            SERVICE_QUALITY = 90
            SERVICE_PROXY = "TEST_SERVICE_PROXY"
            """.getBytes(UTF_8);

    private static final byte[] configDataWithResourceLimit = """
            PLACE_NAME = "PlaceTest"
            SERVICE_NAME = "TEST_SERVICE_NAME"
            SERVICE_TYPE = "ANALYZE"
            SERVICE_DESCRIPTION = "test place"
            SERVICE_COST = 60
            SERVICE_QUALITY = 90
            PLACE_RESOURCE_LIMIT_MILLIS = 10
            SERVICE_PROXY = "TEST_SERVICE_PROXY"
            """.getBytes(UTF_8);

    private static final byte[] configDataMissingCost = """
            PLACE_NAME = "PlaceTest"
            SERVICE_NAME = "TEST_SERVICE_NAME"
            SERVICE_TYPE = "ANALYZE"
            SERVICE_DESCRIPTION = "test place"
            SERVICE_QUALITY = 90
            SERVICE_PROXY = "TEST_SERVICE_PROXY"
            """.getBytes(UTF_8);

    private static final byte[] configDataMissingType = """
            PLACE_NAME = "PlaceTest"
            SERVICE_NAME = "TEST_SERVICE_NAME"
            SERVICE_DESCRIPTION = "test place"
            SERVICE_COST = 60
            SERVICE_QUALITY = 90
            SERVICE_PROXY = "TEST_SERVICE_PROXY"
            """.getBytes(UTF_8);

    private static final byte[] configDataMissingProxy = """
            PLACE_NAME = "PlaceTest"
            SERVICE_NAME = "TEST_SERVICE_NAME"
            SERVICE_DESCRIPTION = "test place"
            SERVICE_COST = 60
            SERVICE_QUALITY = 90
            """.getBytes(UTF_8);

    private static final byte[] configKeyData = """
            TGT_HOST = "localhost"
            TGT_PORT = "8001"
            SERVICE_KEY = "TPROXY.TNAME.ID.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$5050"
            SERVICE_DESCRIPTION = "test place"
            """.getBytes(UTF_8);

    private static final byte[] configKeysData = """
            TGT_HOST = "localhost"
            TGT_PORT = "8001"
            SERVICE_KEY = "TPROXY.TNAME.ID.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$5050"
            SERVICE_KEY = "TP2.TNAME.TRANSFORM.http://@{TGT_HOST}:@{TGT_PORT}/TP2PlaceName$6050"
            SERVICE_KEY = "TP3.TNAME.ANALYZE.http://@{TGT_HOST}:@{TGT_PORT}/TP3PlaceName$7050"
            SERVICE_KEY = "TP4.TNAME.IO.http://@{TGT_HOST}:@{TGT_PORT}/TP4PlaceName$8050"
            SERVICE_DESCRIPTION = "test place"
            """.getBytes(UTF_8);

    private static final byte[] configNoKeysData = """
            TGT_HOST = "localhost"
            TGT_PORT = "8001"
            SERVICE_DESCRIPTION = "bogus"
            """.getBytes(UTF_8);

    private static final byte[] configBadKeyData = """
            TGT_HOST = "localhost"
            TGT_PORT = "8001"
            SERVICE_KEY = "TP4.TNAME.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$8050"
            SERVICE_DESCRIPTION = "bogus"
            """.getBytes(UTF_8);

    private static final byte[] configDeniedData = """
            PLACE_NAME = "PlaceTest"
            SERVICE_NAME = "TEST_SERVICE_NAME"
            SERVICE_TYPE = "ANALYZE"
            SERVICE_DESCRIPTION = "test place with denied list"
            SERVICE_COST = 60
            SERVICE_QUALITY = 90
            SERVICE_PROXY = "TEST_SERVICE_PROXY"
            SERVICE_PROXY = "TEST_SERVICE_PROXY2"
            SERVICE_PROXY_DENY = "TEST_SERVICE_PROXY"
            SERVICE_PROXY_DENY = "TEST_SERVICE_PROXY3"
            SERVICE_PROXY_DENY != "TEST_SERVICE_PROXY3"
            """.getBytes(UTF_8);

    private static final byte[] configDeniedData2 = """
            PLACE_NAME = "PlaceTest"
            SERVICE_NAME = "TEST_SERVICE_NAME"
            SERVICE_TYPE = "ANALYZE"
            SERVICE_DESCRIPTION = "test place with denied list"
            SERVICE_COST = 60
            SERVICE_QUALITY = 90
            SERVICE_PROXY = "TEST_SERVICE_PROXY"
            SERVICE_PROXY_DENY = "TEST_SERVICE_PROXY"
            SERVICE_PROXY_DENY != "*"
            """.getBytes(UTF_8);

    String configDir = System.getProperty(ConfigUtil.CONFIG_DIR_PROPERTY);

    @Override
    @BeforeEach
    public void setUp() throws Exception {

        InputStream config = new ByteArrayInputStream(configData);
        place = new PlaceTest(config, null, "http://localhost:8001/PlaceTest");
    }

    @Override
    @AfterEach
    public void tearDown() throws Exception {
        super.tearDown();
        place.shutDown();
        place = null;
    }

    @Test
    void testConfiguration() {
        assertNotNull(place, "Place created and configured");
        assertEquals("PlaceTest", place.getPlaceName(), "Configured place name");
        assertEquals("TEST_SERVICE_PROXY", place.getPrimaryProxy(), "Primary proxy");
        assertEquals("TEST_SERVICE_PROXY.TEST_SERVICE_NAME.ANALYZE.http://localhost:8001/PlaceTest", place.getKey(), "Key generation");
        DirectoryEntry de = place.getDirectoryEntry();
        assertNotNull(de, "Directory entry");
        assertEquals(60, de.getCost(), "Cost in directory entry");
        assertEquals(90, de.getQuality(), "Quality in directory entry");
        assertEquals("test place", de.getDescription(), "Description in directory entry");

        place.addServiceProxy("FOO");
        place.addServiceProxy("BAR");
        Set<String> proxies = place.getProxies();
        assertNotNull(proxies, "Proxies as a set");
        assertEquals(3, proxies.size(), "Size of proxies set");
        assertTrue(proxies.contains("TEST_SERVICE_PROXY"), "Proxies does not contain original in set");
        assertTrue(proxies.contains("FOO"), "Proxies does not contains new in set");
        assertTrue(proxies.contains("BAR"), "Proxies does not contains last in set");
    }

    @Test
    void testNukem() {
        place.addServiceProxy("FOO-*");
        place.addServiceProxy("BAR(*)");

        IBaseDataObject d = new BaseDataObject();
        d.pushCurrentForm("TEST_SERVICE_PROXY");

        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(0, d.currentFormSize(), "Remove default form");

        d.pushCurrentForm("BAZ");
        d.pushCurrentForm("TEST_SERVICE_PROXY");
        d.pushCurrentForm("QUUZ");
        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(2, d.currentFormSize(), "Remove default form leaving others");

        d.replaceCurrentForm(null);

        d.pushCurrentForm("FOO-WILD");
        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(0, d.currentFormSize(), "Remove dash-wild form");

        d.pushCurrentForm("BAR(WILD)");
        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(0, d.currentFormSize(), "Remove paren-wild form");

        d.pushCurrentForm("FOO(WILD)");
        d.pushCurrentForm("BAR-WILD");
        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(2, d.currentFormSize(), "Do not remove on dash-paren cross wild");
        d.replaceCurrentForm(null);

        d.pushCurrentForm("FOO-BAR-BAZ");
        d.pushCurrentForm("FOO-BAR-BAR(WILD)");
        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(0, d.currentFormSize(), "Remove multi layered wild");

        d.pushCurrentForm("QUUZ(BANG)");
        d.pushCurrentForm("BANG(QUUZ)-FOO(BAR)");
        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(2, d.currentFormSize(), "Do not remove on dash-paren cross wild");
        d.pushCurrentForm("TEST_SERVICE_PROXY");
        place.addServiceProxy("*");
        ((PlaceTest) place).testNukeMyProxies(d);
        assertEquals(0, d.currentFormSize(), "Remove all on full wild");
    }

    @Test
    void testDuplicateProxy() {
        Set<String> proxies = place.getProxies();
        assertEquals(1, proxies.size(), "Place original proxy count ");
        place.addServiceProxy("FOO");
        proxies = place.getProxies();
        assertEquals(2, proxies.size(), "Place proxy count after addServiceProxy");
        place.addServiceProxy("FOO");
        proxies = place.getProxies();
        assertEquals(2, proxies.size(), "Place proxy count after duplicate addServcieProxy");

        place.removeServiceProxy("BAR");
        proxies = place.getProxies();
        assertEquals(2, proxies.size(), "Place proxy count after remove bogus entry");

        place.removeServiceProxy("FOO");
        proxies = place.getProxies();
        assertEquals(1, proxies.size(), "Place proxy count after removeServiceProxy");

        place.removeServiceProxy("TEST_SERVICE_PROXY");
        proxies = place.getProxies();
        assertNotNull(proxies, "No proxy place returns empty set not null");
        assertEquals(0, proxies.size(), "Place has all proxies removed!");

        place.addServiceProxy("FOO");
        proxies = place.getProxies();
        assertEquals(1, proxies.size(), "Place has 1 proxies after add onto an empty");
    }

    @Test
    void testLocOnlyConstructorWithResourceConfigData() {
        try {
            MyStreamConfigedTestPlace mtp = new MyStreamConfigedTestPlace("http://example.com:8001/MyStreamConfigedTestPlace");

            assertTrue(mtp.getFinishedSuperConstructor(), "MyStreamConfigedTestPlace did not initialize");

            mtp.shutDown();
        } catch (IOException iox) {
            fail("Could not initialize MyStreamConfigedTestPlace with one arg constructor", iox);
        }
    }

    @Test
    void testLocOnlyConstructorWithFileConfigDataAndNoPackage() throws IOException, EmissaryException {
        runFileConfiguredTest(false, 1);
    }

    @Test
    void testLocOnlyConstructorWithFileConfigDataAndPackage() throws IOException, EmissaryException {
        runFileConfiguredTest(true, 1);
    }

    private void runFileConfiguredTest(boolean usePackage, int ctorType) throws IOException, EmissaryException {
        Path cfg;
        // Write out the config data to the temp config dir
        if (usePackage) {
            cfg = Path.of(configDir, thisPackage.getName() + ".MyFileConfigedTestPlace" + ConfigUtil.CONFIG_FILE_ENDING);
        } else {
            cfg = Path.of(configDir, "MyFileConfigedTestPlace" + ConfigUtil.CONFIG_FILE_ENDING);
        }

        try (OutputStream fos = Files.newOutputStream(cfg)) {
            fos.write(configData);

            MyFileConfigedTestPlace mtp = null;

            if (ctorType == 1) {
                // No config specified, auto-discovered
                mtp = new MyFileConfigedTestPlace("http://example.com:8001/MyFileConfigedTestPlace");
            } else if (ctorType == 2) {
                // String name of config file
                mtp = new MyFileConfigedTestPlace(cfg.getFileName().toString(), null, "http://example.com:8001/MyTestPlace");
            } else if (ctorType == 3) {
                // Stream input of config
                InputStream config = new ByteArrayInputStream(configData);
                mtp = new MyFileConfigedTestPlace(config, null, "http://example.com:8001/MyTestPlace");
            }

            assertNotNull(mtp, "Test run with bad ctypeType arg?");

            assertTrue(mtp.getFinishedSuperConstructor(), "MyFileConfigedTestPlace did not initialize");

            mtp.shutDown();
        } catch (IOException iox) {
            fail("Could not initialize MyFileConfigedTestPlace with one arg constructor", iox);
        } finally {
            // Clean up the tmp config settings
            restoreConfig();

            Files.deleteIfExists(cfg);
        }
    }

    @Test
    void testConfiguratorOnlyConstructor() throws Exception {
        Configurator cfg = new ServiceConfigGuide();
        cfg.addEntry("SERVICE_KEY", "CFGTEST.ID.CFG_TEST_PLACE.http://myhost.example.com:9999/CfgTestPlace");
        IServiceProviderPlace cfgTestPlace = new PlaceTest(cfg);
        assertNotNull(cfgTestPlace, "Place created and configured");
        assertEquals("CfgTestPlace", cfgTestPlace.getPlaceName(), "Configured place name");
        assertEquals("CFGTEST", cfgTestPlace.getPrimaryProxy(), "Primary proxy");
        DirectoryEntry de = cfgTestPlace.getDirectoryEntry();
        assertNotNull(de, "Directory entry");
        assertEquals(0, de.getCost(), "Cost in directory entry");
        assertEquals(100, de.getQuality(), "Quality in directory entry");
    }

    @Test
    void testRequireOfCostParameter() {
        assertThrows(IOException.class, () -> {
            InputStream config = new ByteArrayInputStream(configDataMissingCost);
            new PlaceTest(config, null, "http://example.com:8001/PlaceTest");
        });
    }

    @Test
    void testMBeanInteration() throws Exception {
        InputStream config = new ByteArrayInputStream(configDataWithResourceLimit);
        place = new PlaceTest(config, null, "http://example.com:8001/PlaceTest");

        assertInstanceOf(ServiceProviderPlaceMBean.class, place, "Place is not an instance of ServiceProviderPlaceMBean");
        List<String> a = ((ServiceProviderPlaceMBean) place).getRunningConfig();
        assertFalse(a.isEmpty(), "Running config must have some entries");
        String stats = ((ServiceProviderPlaceMBean) place).getPlaceStats();
        assertNotNull(stats, "Stats expected");
        long resourceLimit = ((ServiceProviderPlaceMBean) place).getResourceLimitMillis();
        assertEquals(10, resourceLimit, "Resource limit must be saved and returned");

        // These send output to the logger, just verify that they don't npe, they are
        // slightly useful to keep around for using in jconsole
        ((ServiceProviderPlaceMBean) place).dumpPlaceStats();
        ((ServiceProviderPlaceMBean) place).dumpRunningConfig();

    }


    @Test
    void testWithMissingPlaceLocation() throws Exception {
        InputStream config = new ByteArrayInputStream(configData);
        IServiceProviderPlace p = new PlaceTest(config, null, null);
        assertNotNull(p, "Place should be created with default location");
        assertTrue(p.getKey().contains("/PlaceTest"), "Place default location should be in key");

        config = new ByteArrayInputStream(configData);
        p = new PlaceTest(config, null);
        assertNotNull(p, "Place should be created with default location");
        assertTrue(p.getKey().contains("/PlaceTest"), "Place default location should be in key");

        config = new ByteArrayInputStream(configData);
        p = new PlaceTest(config);
        assertNotNull(p, "Place should be created with default location");
        assertTrue(p.getKey().contains("/PlaceTest"), "Place default location should be in key");

        config = new ByteArrayInputStream(configData);
        p = new PlaceTest(config);
        assertNotNull(p, "Place should be created with default location");
        assertTrue(p.getKey().contains("/PlaceTest"), "Place default location should be in key");
    }

    @Test
    void testRequireOfTypeParameter() {
        assertThrows(IOException.class, () -> {
            InputStream config = new ByteArrayInputStream(configDataMissingType);
            new PlaceTest(config, null, "http://example.com:8001/PlaceTest");
        });
    }

    @Test
    void testRequireOfProxyOrKey() {
        assertThrows(IOException.class, () -> {
            InputStream config = new ByteArrayInputStream(configDataMissingProxy);
            new PlaceTest(config, null, "http://example.com:8001/PlaceTest");
        });
    }

    @Test
    void testServiceKeyConfig() {
        try {
            // TPROXY.TNAME.ID.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$5050
            InputStream config = new ByteArrayInputStream(configKeyData);
            PlaceTest tp = new PlaceTest(config, null, "http://example.com:8001/PlaceTest");
            assertEquals("TPlaceName", tp.getPlaceName(), "Configured place name");
            assertEquals("TPROXY", tp.getPrimaryProxy(), "Primary proxy");
            assertEquals("TPROXY.TNAME.ID.http://localhost:8001/TPlaceName", tp.getKey(), "Key generation");
            DirectoryEntry de = tp.getDirectoryEntry();
            assertNotNull(de, "Directory entry");
            assertEquals(50, de.getCost(), "Cost in directory entry");
            assertEquals(50, de.getQuality(), "Quality in directory entry");
            assertEquals("test place", de.getDescription(), "Description in directory entry");

            Set<String> keys = tp.getKeys();
            assertNotNull(keys, "Keys as a set");
            assertEquals(1, keys.size(), "Size of Keys");

            Set<String> proxies = tp.getProxies();
            assertNotNull(proxies, "Proxies as a set");
            assertEquals(1, proxies.size(), "Size of proxies set");
            assertTrue(proxies.contains("TPROXY"), "Proxies contains original in set");
        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void testKeyConfigAddKey() {
        try {
            // TPROXY.TNAME.ID.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$5050
            InputStream config = new ByteArrayInputStream(configKeyData);
            PlaceTest tp = new PlaceTest(config, null, "http://example.com:8001/PlaceTest");
            assertEquals("TPlaceName", tp.getPlaceName(), "Configured place name");

            tp.addKey("TPROXY2.TNAME.IO.http://localhost:8001/TPlaceName$6050");

            Set<String> keys = tp.getKeys();
            assertNotNull(keys, "Keys as a set");
            assertEquals(2, keys.size(), "Size of Keys");

            assertEquals("TPROXY.TNAME.ID.http://localhost:8001/TPlaceName", tp.getKey(), "Key generation uses first on list");

            // Add a bad key
            tp.addKey("TPROXY3.TNAME.http://localhost:8001/TPlaceName$6050");
            keys = tp.getKeys();
            assertNotNull(keys, "Keys as a set after bad key add");
            assertEquals(2, keys.size(), "Size of Keys after bad key add");


            Set<String> proxies = tp.getProxies();
            assertNotNull(proxies, "Proxies as a set");
            assertEquals(2, proxies.size(), "Size of proxies set");
            assertTrue(proxies.contains("TPROXY"), "Proxies contains original in set");
            assertTrue(proxies.contains("TPROXY2"), "Proxies contains original in set");
        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void testKeyConfigPlaceNameCtor() {
        try {
            InputStream config = new ByteArrayInputStream(configKeyData);
            PlaceTest tp = new PlaceTest(config);
            assertEquals("TPlaceName", tp.getPlaceName(), "Configured place name");
            assertEquals("TPROXY.TNAME.ID.http://localhost:8001/TPlaceName", tp.getKey(), "Key generation uses first on list");

            Set<String> keys = tp.getKeys();
            assertNotNull(keys, "Keys as a set");
            assertEquals(1, keys.size(), "Size of Keys");

        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void testKeyConfigShortPlaceName() {
        try {
            InputStream config = new ByteArrayInputStream(configKeyData);
            PlaceTest tp = new PlaceTest(config, null, "PlaceTest");
            assertEquals("TPlaceName", tp.getPlaceName(), "Configured place name");
        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void testNoKeyInConfig() {
        assertThrows(IOException.class, () -> {
            InputStream config = new ByteArrayInputStream(configNoKeysData);
            new PlaceTest(config);
        });
    }

    @Test
    void testBadKeyInConfig() {
        assertThrows(IOException.class, () -> {
            InputStream config = new ByteArrayInputStream(configBadKeyData);
            new PlaceTest(config);
        });
    }

    @Test
    void testNoArgCtor() throws EmissaryException {
        // Point config to this package to find default config
        setConfig(null, true);
        try {
            PlaceTest tp = new PlaceTest();
            assertEquals("TestFooPlace", tp.getPlaceName(), "Configured place name");
        } catch (IOException iox) {
            fail("Place should have configured with no arg ctor", iox);
        } finally {
            restoreConfig();
        }
    }

    @Test
    void testKeysConfig() {
        try {
            // SERVICE_KEY = "TPROXY.TNAME.ID.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$5050"
            // SERVICE_KEY = "TP2.TNAME.TRANSFORM.http://@{TGT_HOST}:@{TGT_PORT}/TP2PlaceName$6050"
            // SERVICE_KEY = "TP3.TNAME.ANALYZE.http://@{TGT_HOST}:@{TGT_PORT}/TP3PlaceName$7050"
            // SERVICE_KEY = "TP4.TNAME.IO.http://@{TGT_HOST}:@{TGT_PORT}/TP4PlaceName$8050"
            InputStream config = new ByteArrayInputStream(configKeysData);
            PlaceTest tp = new PlaceTest(config);
            assertEquals("TPlaceName", tp.getPlaceName(), "Configured place name");
            assertEquals("TPROXY", tp.getPrimaryProxy(), "Primary proxy");
            assertEquals("TPROXY.TNAME.ID.http://localhost:8001/TPlaceName", tp.getKey(), "Key generation uses first key");

            // Check directory entries
            DirectoryEntry de = tp.getDirectoryEntry();
            assertNotNull(de, "Directory entry");
            assertEquals(50, de.getCost(), "Cost in directory entry");
            assertEquals(50, de.getQuality(), "Quality in directory entry");
            assertEquals("test place", de.getDescription(), "Description in directory entry");

            // Check keys
            Set<String> keys = tp.getKeys();
            assertNotNull(keys, "Keys as a set");
            assertEquals(4, keys.size(), "Size of Keys");

            // Check namespace
            for (String k : keys) {
                String sl = KeyManipulator.getServiceLocation(k);
                try {
                    Object place = Namespace.lookup(sl);
                    assertNotNull(place, "Place must be found by service location");
                    assertSame(place, tp, "Place bound by service location must be correct object");
                } catch (Exception ex) {
                    fail("Should have found " + sl + " in namespace", ex);
                }
            }

            // Check proxies
            Set<String> proxies = tp.getProxies();
            assertNotNull(proxies, "Proxies as a set");
            assertEquals(4, proxies.size(), "Size of proxies set");
            assertTrue(proxies.contains("TPROXY"), "Proxies does not contain original in set");
            assertTrue(proxies.contains("TP2"), "Proxies does not contain original in set");
            assertTrue(proxies.contains("TP3"), "Proxies does not contain original in set");
            assertTrue(proxies.contains("TP4"), "Proxies does not contain original in set");
        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void testKeyRemoval() {
        try {
            // TPROXY.TNAME.ID.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$5050
            InputStream config = new ByteArrayInputStream(configKeyData);
            PlaceTest tp = new PlaceTest(config);
            assertEquals("TPlaceName", tp.getPlaceName(), "Configured place name");
            tp.removeKey("TPROXY.TNAME.ID.http://localhost:8001/TPlaceName$5050");
            assertEquals("", tp.getPrimaryProxy(), "Primary proxy empty after key removal");
            assertEquals(0, tp.getKeys().size(), "Key size after removal must be 0");
            assertEquals(0, tp.getProxies().size(), "Proxy size after removal must be 0");
        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void testBogusKeyRemoval() {
        try {
            // TPROXY.TNAME.ID.http://@{TGT_HOST}:@{TGT_PORT}/TPlaceName$5050
            InputStream config = new ByteArrayInputStream(configKeyData);
            PlaceTest tp = new PlaceTest(config);
            assertEquals("TPlaceName", tp.getPlaceName(), "Configured place name");
            tp.removeKey("TPROXY.TNAME.ANALYZE.http://localhost:8001/TPlaceName$5050");
            assertEquals("TPROXY", tp.getPrimaryProxy(), "Primary proxy present after bogus key removal");
            assertEquals(1, tp.getKeys().size(), "Key size after bogus removal must be 1");
        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void testDeniedServiceProxy() {
        try {
            InputStream config = new ByteArrayInputStream(configDeniedData);
            IServiceProviderPlace p = new PlaceTest(config);
            assertEquals("PlaceTest", p.getPlaceName(), "Configured place name");
            assertTrue(p.isDenied("TEST_SERVICE_PROXY"), "TEST_SERVICE_PROXY should be denied");
            assertTrue(!p.isDenied("TEST_SERVICE_PROXY2"), "TEST_SERVICE_PROXY2 should be allowed");
            assertTrue(!p.isDenied("TEST_SERVICE_PROXY3"), "TEST_SERVICE_PROXY3 should be allowed");

            InputStream config2 = new ByteArrayInputStream(configDeniedData2);
            IServiceProviderPlace p2 = new PlaceTest(config2);
            assertTrue(!p2.isDenied("TEST_SERVICE_PROXY"), "TEST_SERVICE_PROXY should be allowed");
            assertTrue(!p2.isDenied("TEST_SERVICE_PROXY2"), "TEST_SERVICE_PROXY2 should be allowed");
        } catch (IOException iox) {
            fail("Place should have configured with SERVICE_KEY", iox);
        }
    }

    @Test
    void parallelHeavyDutyProcessingRunsPayloadsConcurrentlyAndPreservesResultOrder() throws Exception {
        Configurator parallelConfig = new ServiceConfigGuide();
        parallelConfig.addEntry("SERVICE_KEY", "CFGTEST.ID.CFG_TEST_PLACE.http://localhost:8001/ParallelPlace");
        parallelConfig.addEntry(PLACE_HD_PROCESSING_THREADS, "2");
        ParallelPlace parallelPlace = new ParallelPlace(parallelConfig);
        List<IBaseDataObject> payloads = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            IBaseDataObject payload = DataObjectFactory.getInstance(new byte[0], "parallel-" + i, "text");
            payload.setParameter("INPUT_ID", Integer.toString(i));
            payloads.add(payload);
        }
        String agentBinding = Thread.currentThread().getName();
        Namespace.bind(agentBinding, new HDMobileAgent());

        try {
            assertTrue(parallelPlace.isBatchProcessingEnabled());
            List<IBaseDataObject> sprouts = parallelPlace.agentProcessHeavyDuty(payloads);

            assertEquals(4, sprouts.size());
            assertEquals(List.of("0", "1", "2", "3"),
                    sprouts.stream().map(sprout -> sprout.getParameterAsString("SOURCE_ID")).toList());
            assertEquals(2, parallelPlace.getMaximumConcurrentCalls());
            assertEquals(List.of(1, 1, 1, 1), payloads.stream().map(IBaseDataObject::getNumChildren).toList());
        } finally {
            Namespace.unbind(agentBinding);
            parallelPlace.shutDown();
        }
    }

    @Test
    void processHeavyDutyOverrideMayReturnAListSubtype() throws Exception {
        CovariantHeavyDutyPlace covariantPlace = new CovariantHeavyDutyPlace(new ByteArrayInputStream(configData));
        try {
            covariantPlace.process(new BaseDataObject());
        } finally {
            covariantPlace.shutDown();
        }
    }

    @Test
    void customBatchHookReceivesImmutableInputsAndMapsSproutsToParentsInOrder() throws Exception {
        BatchHookPlace batchPlace = new BatchHookPlace(heavyDutyConfig("BatchHookPlace", 1), BatchHookResult.VALID);
        List<IBaseDataObject> payloads = List.of(
                batchPayload("first"),
                batchPayload("second"));

        try {
            List<IBaseDataObject> sprouts = batchPlace.agentProcessHeavyDuty(payloads);

            assertEquals(1, batchPlace.getBatchCalls());
            assertTrue(batchPlace.wasInputUnmodifiable());
            assertEquals(List.of("first", "second"), batchPlace.getInputOrder());
            assertEquals(List.of("first-child", "second-child-a", "second-child-b"),
                    sprouts.stream().map(IBaseDataObject::shortName).toList());
            assertEquals(List.of(1, 2), payloads.stream().map(IBaseDataObject::getNumChildren).toList());
        } finally {
            batchPlace.shutDown();
        }
    }

    @Test
    void customBatchHookRejectsMissingOrNullPerPayloadResults() throws Exception {
        List<IBaseDataObject> payloads = List.of(batchPayload("first"), batchPayload("second"));
        for (BatchHookResult result : List.of(BatchHookResult.WRONG_SIZE, BatchHookResult.NULL_GROUP)) {
            BatchHookPlace batchPlace = new BatchHookPlace(heavyDutyConfig("MalformedBatchPlace", 1), result);
            try {
                assertThrows(IllegalStateException.class, () -> batchPlace.agentProcessHeavyDutyBatch(payloads));
            } finally {
                batchPlace.shutDown();
            }
        }
    }

    @Test
    void customBatchHookExceptionFailsTheWholeSelectedGroup() throws Exception {
        BatchHookPlace batchPlace = new BatchHookPlace(heavyDutyConfig("FailedBatchPlace", 1), BatchHookResult.THROW);
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> batchPlace.agentProcessHeavyDutyBatch(List.of(batchPayload("first"), batchPayload("second"))));
            assertEquals(1, batchPlace.getBatchCalls());
        } finally {
            batchPlace.shutDown();
        }
    }

    @Test
    void oneWorkerFailureMarksOnlyItsPayloadAndWorkerContextIsCleanedUp() throws Exception {
        ParallelPlace parallelPlace = new ParallelPlace(heavyDutyConfig("FailingParallelPlace", 2));
        List<IBaseDataObject> payloads = List.of(batchPayload("fail"), batchPayload("ok"));
        String agentBinding = Thread.currentThread().getName();
        Map<String, String> originalMdc = MDC.getCopyOfContextMap();
        Namespace.bind(agentBinding, new HDMobileAgent());
        MDC.put(MDCConstants.SHORT_NAME, "caller-context");

        try {
            List<IBaseDataObject> sprouts = parallelPlace.agentProcessHeavyDuty(payloads);

            assertEquals(1, sprouts.size());
            assertEquals("ok", sprouts.getFirst().getParameterAsString("SOURCE_ID"));
            assertEquals(Form.ERROR, payloads.getFirst().currentForm());
            assertTrue(payloads.getFirst().getProcessingError().contains("expected worker failure"));
            assertEquals(0, payloads.getFirst().getNumChildren());
            assertEquals(1, payloads.getLast().getNumChildren());
            assertEquals(2, parallelPlace.getNamespaceBindings());
            assertEquals(Set.of(payloads.getFirst().shortName(), payloads.getLast().shortName()), Set.copyOf(parallelPlace.getWorkerShortNames()));
            assertEquals("caller-context", MDC.get(MDCConstants.SHORT_NAME));
            for (String workerName : parallelPlace.getWorkerThreadNames()) {
                assertThrows(NamespaceException.class, () -> Namespace.lookup(workerName));
            }
        } finally {
            if (originalMdc == null) {
                MDC.clear();
            } else {
                MDC.setContextMap(originalMdc);
            }
            Namespace.unbind(agentBinding);
            parallelPlace.shutDown();
        }
    }

    @Test
    void parallelWorkersDoNotLeakMdcBetweenPayloads() throws Exception {
        ContextCheckingParallelPlace parallelPlace = new ContextCheckingParallelPlace(heavyDutyConfig("MdcParallelPlace", 2));
        List<IBaseDataObject> payloads = List.of(batchPayload("one"), batchPayload("two"), batchPayload("three"), batchPayload("four"));
        String agentBinding = Thread.currentThread().getName();
        Map<String, String> originalMdc = MDC.getCopyOfContextMap();
        Namespace.bind(agentBinding, new HDMobileAgent());
        MDC.put(MDCConstants.SHORT_NAME, "caller-context");

        try {
            parallelPlace.agentProcessHeavyDuty(payloads);

            assertEquals(List.of("<absent>", "<absent>", "<absent>", "<absent>"), parallelPlace.getDirtyContextValues());
            assertEquals(2, parallelPlace.getWorkerThreadNames().size());
            assertEquals("caller-context", MDC.get(MDCConstants.SHORT_NAME));
            for (String workerName : parallelPlace.getWorkerThreadNames()) {
                assertThrows(NamespaceException.class, () -> Namespace.lookup(workerName));
            }
        } finally {
            if (originalMdc == null) {
                MDC.clear();
            } else {
                MDC.setContextMap(originalMdc);
            }
            Namespace.unbind(agentBinding);
            parallelPlace.shutDown();
        }
    }

    @Test
    void interruptingParallelBatchRestoresCallerInterruptAndStopsWorkers() throws IOException, InterruptedException {
        InterruptibleParallelPlace parallelPlace = new InterruptibleParallelPlace(heavyDutyConfig("InterruptedParallelPlace", 2));
        List<IBaseDataObject> payloads = List.of(batchPayload("one"), batchPayload("two"));
        CountDownLatch callerFinished = new CountDownLatch(1);
        AtomicReference<Throwable> callerFailure = new AtomicReference<>();
        AtomicBoolean callerInterruptRestored = new AtomicBoolean();
        Thread caller = new Thread(() -> {
            Namespace.bind(Thread.currentThread().getName(), new HDMobileAgent());
            try {
                parallelPlace.agentProcessHeavyDuty(payloads);
            } catch (Throwable failure) {
                callerFailure.set(failure);
                callerInterruptRestored.set(Thread.currentThread().isInterrupted());
            } finally {
                Namespace.unbind(Thread.currentThread().getName());
                callerFinished.countDown();
            }
        }, "interrupted-batch-caller");

        try {
            caller.start();
            assertTrue(parallelPlace.awaitWorkersStarted(5, TimeUnit.SECONDS));
            interruptThread(caller);
            assertTrue(callerFinished.await(5, TimeUnit.SECONDS));
            assertInstanceOf(InterruptedException.class, callerFailure.get());
            assertTrue(callerInterruptRestored.get());
            assertTrue(parallelPlace.awaitWorkerInterrupts(5, TimeUnit.SECONDS));
        } finally {
            caller.join(5000);
            parallelPlace.shutDown();
        }
    }

    @Test
    void shutdownWaitsForActiveBatchWorkersAndTerminatesTheExecutor() throws IOException, InterruptedException {
        BlockingParallelPlace parallelPlace = new BlockingParallelPlace(heavyDutyConfig("LifecycleParallelPlace", 2));
        List<IBaseDataObject> payloads = List.of(batchPayload("one"), batchPayload("two"));
        CountDownLatch callerFinished = new CountDownLatch(1);
        CountDownLatch shutdownStarted = new CountDownLatch(1);
        CountDownLatch shutdownFinished = new CountDownLatch(1);
        AtomicReference<Throwable> callerFailure = new AtomicReference<>();
        Thread caller = new Thread(() -> {
            Namespace.bind(Thread.currentThread().getName(), new HDMobileAgent());
            try {
                parallelPlace.agentProcessHeavyDuty(payloads);
            } catch (Throwable failure) {
                callerFailure.set(failure);
            } finally {
                Namespace.unbind(Thread.currentThread().getName());
                callerFinished.countDown();
            }
        }, "lifecycle-batch-caller");
        Thread shutdown = new Thread(() -> {
            shutdownStarted.countDown();
            parallelPlace.shutDown();
            shutdownFinished.countDown();
        }, "lifecycle-place-shutdown");

        try {
            caller.start();
            assertTrue(parallelPlace.awaitWorkersStarted(5, TimeUnit.SECONDS));
            shutdown.start();
            assertTrue(shutdownStarted.await(5, TimeUnit.SECONDS));
            assertFalse(shutdownFinished.await(100, TimeUnit.MILLISECONDS), "shutdown should wait for active workers");
            parallelPlace.releaseWorkers();

            assertTrue(callerFinished.await(5, TimeUnit.SECONDS));
            assertTrue(shutdownFinished.await(5, TimeUnit.SECONDS));
            assertNull(callerFailure.get());
            shutdown.join(5000);
            for (Thread worker : parallelPlace.getWorkerThreads()) {
                assertFalse(worker.isAlive(), "worker should stop after place shutdown");
                assertThrows(NamespaceException.class, () -> Namespace.lookup(worker.getName()));
            }
        } finally {
            parallelPlace.releaseWorkers();
            caller.join(5000);
            shutdown.join(7000);
            parallelPlace.shutDown();
        }
    }

    private static Configurator heavyDutyConfig(String placeName, int workers) {
        Configurator config = new ServiceConfigGuide();
        config.addEntry("SERVICE_KEY", "CFGTEST.ID.CFG_TEST_PLACE.http://localhost:8001/" + placeName);
        config.addEntry(PLACE_HD_PROCESSING_THREADS, Integer.toString(workers));
        return config;
    }

    private static IBaseDataObject batchPayload(String id) {
        IBaseDataObject payload = DataObjectFactory.getInstance(new byte[0], id, "text");
        payload.setParameter("INPUT_ID", id);
        return payload;
    }

    @SuppressWarnings("Interruption") // The worker interruption is the behavior under test.
    private static void interruptThread(Thread thread) {
        thread.interrupt();
    }

    private static final class PlaceTest extends ServiceProviderPlace {

        public PlaceTest() throws IOException {
            super();
        }

        public PlaceTest(InputStream config) throws IOException {
            super(config);
        }

        public PlaceTest(InputStream config, @Nullable String loc) throws IOException {
            super(config, loc);
        }

        public PlaceTest(InputStream config, @Nullable String dir, @Nullable String loc) throws IOException {
            super(config, dir, loc);
        }

        public PlaceTest(Configurator configs) throws IOException {
            super(configs);
        }

        @Override
        public void process(IBaseDataObject d) {
            assertNotNull(d);
        }

        public void testNukeMyProxies(IBaseDataObject d) {
            nukeMyProxies(d);
        }

    }

    private static final class ParallelPlace extends ServiceProviderPlace {
        private final CyclicBarrier twoPayloadsStarted = new CyclicBarrier(2);
        private final AtomicInteger concurrentCalls = new AtomicInteger();
        private final AtomicInteger maximumConcurrentCalls = new AtomicInteger();
        private final AtomicInteger namespaceBindings = new AtomicInteger();
        private final Set<String> workerThreadNames = ConcurrentHashMap.newKeySet();
        private final List<String> workerShortNames = Collections.synchronizedList(new ArrayList<>());

        ParallelPlace(Configurator config) throws IOException {
            super(config);
        }

        @Override
        public List<IBaseDataObject> processHeavyDuty(IBaseDataObject payload) {
            String workerName = Thread.currentThread().getName();
            workerThreadNames.add(workerName);
            try {
                if (Namespace.lookup(workerName) instanceof HDMobileAgent) {
                    namespaceBindings.incrementAndGet();
                }
            } catch (NamespaceException ignored) {
                // The test asserts that every worker had its agent context bound.
            }
            workerShortNames.add(MDC.get(MDCConstants.SHORT_NAME));
            MDC.put("test.worker.dirty", "worker-context");
            int activeCalls = concurrentCalls.incrementAndGet();
            maximumConcurrentCalls.accumulateAndGet(activeCalls, Math::max);
            try {
                twoPayloadsStarted.await(5, TimeUnit.SECONDS);
                if ("fail".equals(payload.getParameterAsString("INPUT_ID"))) {
                    throw new IllegalStateException("expected worker failure");
                }
                IBaseDataObject sprout = DataObjectFactory.getInstance(new byte[0], "child-" + payload.getParameterAsString("INPUT_ID"), "text");
                sprout.setParameter("SOURCE_ID", payload.getParameterAsString("INPUT_ID"));
                return List.of(sprout);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Configured worker threads were interrupted", e);
            } catch (BrokenBarrierException | TimeoutException e) {
                throw new AssertionError("Configured worker threads did not process payloads concurrently", e);
            } finally {
                concurrentCalls.decrementAndGet();
            }
        }

        int getMaximumConcurrentCalls() {
            return maximumConcurrentCalls.get();
        }

        int getNamespaceBindings() {
            return namespaceBindings.get();
        }

        Set<String> getWorkerThreadNames() {
            return Set.copyOf(workerThreadNames);
        }

        List<String> getWorkerShortNames() {
            synchronized (workerShortNames) {
                return List.copyOf(workerShortNames);
            }
        }
    }

    private enum BatchHookResult {
        VALID, WRONG_SIZE, NULL_GROUP, THROW
    }

    private static final class BatchHookPlace extends ServiceProviderPlace {
        private final BatchHookResult result;
        private final AtomicInteger batchCalls = new AtomicInteger();
        private final AtomicBoolean inputUnmodifiable = new AtomicBoolean();
        private final List<String> inputOrder = Collections.synchronizedList(new ArrayList<>());

        BatchHookPlace(Configurator config, BatchHookResult result) throws IOException {
            super(config);
            this.result = result;
        }

        @Override
        public List<List<IBaseDataObject>> processHeavyDutyBatch(List<IBaseDataObject> payloads) {
            batchCalls.incrementAndGet();
            try {
                payloads.add(payloads.getFirst());
            } catch (UnsupportedOperationException expected) {
                inputUnmodifiable.set(true);
            }
            payloads.forEach(payload -> inputOrder.add(payload.getParameterAsString("INPUT_ID")));

            if (result == BatchHookResult.THROW) {
                throw new IllegalArgumentException("expected batch-wide failure");
            }
            if (result == BatchHookResult.WRONG_SIZE) {
                return List.of(List.of());
            }
            if (result == BatchHookResult.NULL_GROUP) {
                return Arrays.asList(List.of(), null);
            }

            List<List<IBaseDataObject>> sprouts = new ArrayList<>();
            for (IBaseDataObject payload : payloads) {
                String id = payload.getParameterAsString("INPUT_ID");
                if ("first".equals(id)) {
                    sprouts.add(List.of(DataObjectFactory.getInstance(new byte[0], "first-child", "text")));
                } else {
                    sprouts.add(List.of(
                            DataObjectFactory.getInstance(new byte[0], "second-child-a", "text"),
                            DataObjectFactory.getInstance(new byte[0], "second-child-b", "text")));
                }
            }
            return sprouts;
        }

        int getBatchCalls() {
            return batchCalls.get();
        }

        boolean wasInputUnmodifiable() {
            return inputUnmodifiable.get();
        }

        List<String> getInputOrder() {
            synchronized (inputOrder) {
                return List.copyOf(inputOrder);
            }
        }
    }

    private static final class InterruptibleParallelPlace extends ServiceProviderPlace {
        private final CountDownLatch workersStarted = new CountDownLatch(2);
        private final CountDownLatch workerInterrupts = new CountDownLatch(2);

        InterruptibleParallelPlace(Configurator config) throws IOException {
            super(config);
        }

        @Override
        public List<IBaseDataObject> processHeavyDuty(IBaseDataObject payload) {
            workersStarted.countDown();
            try {
                new CountDownLatch(1).await(5, TimeUnit.SECONDS);
                return List.of();
            } catch (InterruptedException expected) {
                workerInterrupts.countDown();
                Thread.currentThread().interrupt();
                return List.of();
            }
        }

        boolean awaitWorkersStarted(long timeout, TimeUnit unit) throws InterruptedException {
            return workersStarted.await(timeout, unit);
        }

        boolean awaitWorkerInterrupts(long timeout, TimeUnit unit) throws InterruptedException {
            return workerInterrupts.await(timeout, unit);
        }
    }

    private static final class ContextCheckingParallelPlace extends ServiceProviderPlace {
        private final CyclicBarrier twoPayloadsStarted = new CyclicBarrier(2);
        private final Set<String> workerThreadNames = ConcurrentHashMap.newKeySet();
        private final List<String> dirtyContextValues = Collections.synchronizedList(new ArrayList<>());

        ContextCheckingParallelPlace(Configurator config) throws IOException {
            super(config);
        }

        @Override
        public List<IBaseDataObject> processHeavyDuty(IBaseDataObject payload) {
            workerThreadNames.add(Thread.currentThread().getName());
            String dirtyContext = MDC.get("test.worker.dirty");
            dirtyContextValues.add(dirtyContext == null ? "<absent>" : dirtyContext);
            MDC.put("test.worker.dirty", payload.getParameterAsString("INPUT_ID"));
            try {
                twoPayloadsStarted.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("workers were interrupted while checking MDC isolation", e);
            } catch (BrokenBarrierException | TimeoutException e) {
                throw new AssertionError("configured workers did not reach the MDC isolation barrier", e);
            }
            return List.of();
        }

        Set<String> getWorkerThreadNames() {
            return Set.copyOf(workerThreadNames);
        }

        List<String> getDirtyContextValues() {
            synchronized (dirtyContextValues) {
                return List.copyOf(dirtyContextValues);
            }
        }
    }

    private static final class BlockingParallelPlace extends ServiceProviderPlace {
        private final CountDownLatch workersStarted = new CountDownLatch(2);
        private final CountDownLatch releaseWorkers = new CountDownLatch(1);
        private final List<Thread> workerThreads = Collections.synchronizedList(new ArrayList<>());

        BlockingParallelPlace(Configurator config) throws IOException {
            super(config);
        }

        @Override
        public List<IBaseDataObject> processHeavyDuty(IBaseDataObject payload) {
            workerThreads.add(Thread.currentThread());
            workersStarted.countDown();
            try {
                if (!releaseWorkers.await(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("test did not release the blocked worker");
                }
                return List.of();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("worker interrupted before test released it", e);
            }
        }

        boolean awaitWorkersStarted(long timeout, TimeUnit unit) throws InterruptedException {
            return workersStarted.await(timeout, unit);
        }

        void releaseWorkers() {
            releaseWorkers.countDown();
        }

        List<Thread> getWorkerThreads() {
            synchronized (workerThreads) {
                return List.copyOf(workerThreads);
            }
        }
    }

    private static final class CovariantHeavyDutyPlace extends ServiceProviderPlace {
        CovariantHeavyDutyPlace(InputStream config) throws IOException {
            super(config);
        }

        @Override
        @SuppressWarnings("NonApiType") // A concrete List subtype exercises the return-type check.
        public ArrayList<IBaseDataObject> processHeavyDuty(IBaseDataObject payload) {
            return new ArrayList<>();
        }
    }
}
