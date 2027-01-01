package emissary.id;

import emissary.config.ConfigUtil;
import emissary.config.Configurator;
import emissary.core.DataObjectFactory;
import emissary.core.Form;
import emissary.core.IBaseDataObject;
import emissary.place.IServiceProviderPlace;
import emissary.test.core.junit5.IdentificationTest;
import emissary.test.core.junit5.LogbackTester;
import emissary.util.io.ResourceReader;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.Arguments;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnixFilePlaceTest extends IdentificationTest {

    private UnixFilePlace place;

    public static Stream<? extends Arguments> data() {
        return getMyTestParameterFiles(UnixFilePlaceTest.class);
    }

    @Override
    public IServiceProviderPlace createPlace() throws IOException {
        return new UnixFilePlace();
    }

    @Test
    void testMultiStepRuleAtBottomOfMagicFile() throws Exception {
        ResourceReader rr = new ResourceReader();
        Configurator configG = ConfigUtil.getConfigInfo(UnixFilePlace.class);
        configG.addEntry("MAGIC_FILE", rr.getResource(rr.getResourceName(thisPackage, this.getClass().getSimpleName() + "/test.magic")).getFile());
        place = new UnixFilePlace(configG);

        String resource = rr.getResourceName(thisPackage, this.getClass().getSimpleName() + "/multiStepEndingRule.test");
        try (LogbackTester logbackTester = new LogbackTester(UnixFilePlace.class.getName())) {
            try (InputStream doc = rr.getResourceAsStream(resource)) {
                byte[] data = IOUtils.toByteArray(doc);
                IBaseDataObject payload = DataObjectFactory.getInstance(data, resource, Form.UNKNOWN);
                place.agentProcessHeavyDuty(payload);
                assertTrue(StringUtils.isBlank(payload.getProcessingError()), "Expected no processing error");
            }
            // the initialized values passed in here indicate that no exception has been thrown
            logbackTester.checkLogList(Collections.emptyList());
        }
    }

    @Test
    void testProcessMethod() throws Exception {
        ResourceReader rr = new ResourceReader();
        Configurator configInfo = ConfigUtil.getConfigInfo(UnixFilePlace.class);
        String resource = rr.getResourceName(thisPackage, this.getClass().getSimpleName() + "/PDF.dat");
        place = new UnixFilePlace(configInfo);

        try (InputStream doc = rr.getResourceAsStream(resource)) {
            byte[] data = IOUtils.toByteArray(doc);
            IBaseDataObject payload = DataObjectFactory.getInstance(data, resource);
            place.process(payload);

            // verify "PDF document, version 1.3" has been processed and simplified to "PDF"
            assertEquals("PDF", payload.currentForm());
        }
    }

    @Test
    void testProcessAllFalse() throws Exception {
        ResourceReader rr = new ResourceReader();
        Configurator configInfo = ConfigUtil.getConfigInfo(UnixFilePlace.class);
        String resource = rr.getResourceName(thisPackage, this.getClass().getSimpleName() + "/PDF.dat");
        place = new UnixFilePlace(configInfo);
        // set all process boolean variables to false
        place.chop = false;
        place.replace = false;
        place.upcase = false;
        place.removeCommas = false;

        try (InputStream doc = rr.getResourceAsStream(resource)) {
            byte[] data = IOUtils.toByteArray(doc);
            IBaseDataObject payload = DataObjectFactory.getInstance(data, resource);
            place.process(payload);

            // verify after process that currentForm has no removal of spaces, commas, and is not upper case
            assertNotEquals("PDF", payload.currentForm(), "currentForm should not simplify to PDF");
            assertTrue(payload.currentForm().contains(" "));
            assertNotEquals(payload.currentForm().toUpperCase(Locale.ROOT), payload.currentForm());
            assertTrue(payload.currentForm().contains(","));
        }
    }

    // the chop does the heavy lifting for this process, so set that to false and verify all other pieces are working
    // correctly
    @Test
    void testProcessOnlyChopFalse() throws Exception {
        ResourceReader rr = new ResourceReader();
        Configurator configInfo = ConfigUtil.getConfigInfo(UnixFilePlace.class);
        String resource = rr.getResourceName(thisPackage, this.getClass().getSimpleName() + "/PDF.dat");
        place = new UnixFilePlace(configInfo);
        // set chop to false
        place.chop = false;
        // set all other variables to true for testing purposes
        place.replace = true;
        place.upcase = true;
        place.removeCommas = true;

        try (InputStream doc = rr.getResourceAsStream(resource)) {
            byte[] data = IOUtils.toByteArray(doc);
            IBaseDataObject payload = DataObjectFactory.getInstance(data, resource);
            place.process(payload);

            // verify after process that currentForm replaced spaces with "_", removed commas, and was made upper case
            assertEquals("PDF_DOCUMENT_VERSION_1.3", payload.currentForm());
        }
    }
}
