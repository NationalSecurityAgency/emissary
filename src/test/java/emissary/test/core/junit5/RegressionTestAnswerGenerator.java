package emissary.test.core.junit5;

import emissary.core.IBaseDataObject;
import emissary.util.io.ResourceReader;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.fail;

public class RegressionTestAnswerGenerator extends AnswerGenerator {

    @Override
    protected void tweakFinalIbdoBeforeSerialization(final String resource, final IBaseDataObject finalIbdo) {
        try {
            final Path datFileUrl = Path.of(new ResourceReader().getResource(resource).toURI());
            final InitialFinalFormFormat datFile = new InitialFinalFormFormat(datFileUrl);
            if (!finalIbdo.currentForm().equals(datFile.getFinalForm())) {
                fail(String.format(Locale.ROOT,
                        "Final form from place [%s] didn't match final form in filename [%s]", finalIbdo.currentForm(),
                        datFile.getFinalForm()));
            }
        } catch (final URISyntaxException e) {
            fail("Couldn't get path for resource: " + resource, e);
        }

        fixDisposeRunnables(finalIbdo);
    }
}
