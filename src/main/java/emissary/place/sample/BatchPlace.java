package emissary.place.sample;

import emissary.config.Configurator;
import emissary.core.IBaseDataObject;
import emissary.core.ResourceException;
import emissary.place.ServiceProviderPlace;

import java.io.IOException;
import java.util.List;

/**
 * This place writes a parameter based on whether the input data was batched or not. Overriding
 * {@link #processHeavyDutyBatch(List)} makes the framework hand this place the full sibling payload list at once.
 */
public class BatchPlace extends ServiceProviderPlace {
    public static final String ENABLE_BATCH_PROCESSING = "ENABLE_BATCH_PROCESSING";
    public static final String PROCESSED = "PROCESSED";
    public static final String SINGLE = "SINGLE";
    public static final String BATCH = "BATCH";

    /**
     * Create the place with an existing {@link Configurator}.
     *
     * @param configs config data
     */
    public BatchPlace(Configurator configs) throws IOException {
        super(configs);
    }

    @Override
    public List<IBaseDataObject> processHeavyDutyBatch(List<IBaseDataObject> dList) throws ResourceException {
        if (!configG.findBooleanEntry(ENABLE_BATCH_PROCESSING, false)) {
            // Fall back to per-payload processing to demonstrate the non-batch path
            return super.processHeavyDutyBatch(dList);
        }
        for (IBaseDataObject d : dList) {
            d.setParameter(PROCESSED, BATCH);
        }
        return List.of();
    }

    @Override
    public void process(IBaseDataObject d) {
        d.setParameter(PROCESSED, SINGLE);
    }
}
