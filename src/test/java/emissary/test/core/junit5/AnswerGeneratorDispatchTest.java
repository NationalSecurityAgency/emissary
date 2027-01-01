package emissary.test.core.junit5;

import emissary.core.IBaseDataObject;
import emissary.core.IBaseDataObjectXmlCodecs;
import emissary.place.IServiceProviderPlace;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the compatibility contract of {@link AnswerGenerator}: custom generators that override the six-argument
 * {@code generateAnswerFiles} method must still be invoked when the framework calls the seven-argument entry point.
 */
class AnswerGeneratorDispatchTest {

    @Test
    void sixArgumentOverrideIsInvokedThroughSevenArgumentEntryPoint() {
        AtomicBoolean invoked = new AtomicBoolean(false);
        AnswerGenerator generator = new AnswerGenerator() {
            @Override
            public void generateAnswerFiles(String resource, IServiceProviderPlace place, IBaseDataObject initialIbdo,
                    IBaseDataObjectXmlCodecs.ElementEncoders encoders, AtomicReference<Class<?>> answerFileClassRef,
                    String logbackLoggerName) {
                invoked.set(true);
            }

            @Override
            protected void tweakFinalIbdoBeforeSerialization(String resource, IBaseDataObject finalIbdo) {
                // No-op: the six-argument override above is what this test exercises.
            }
        };

        generator.generateAnswerFiles("dat", "answer", null, null, null, null, null);

        assertTrue(invoked.get(),
                "Overridden six-argument generateAnswerFiles should be invoked by the seven-argument entry point");
    }
}
