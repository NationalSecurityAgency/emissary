package emissary.test.core.junit5;

import emissary.core.IBaseDataObject;

public class ExtractionTestAnswerGenerator extends AnswerGenerator {

    @Override
    protected boolean mergeExistingAnswerDocument() {
        return true;
    }

    @Override
    protected void tweakFinalIbdoBeforeSerialization(final String resource, final IBaseDataObject finalIbdo) {
        fixDisposeRunnables(finalIbdo);
    }
}
