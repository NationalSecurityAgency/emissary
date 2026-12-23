package emissary.place.sample;

import emissary.core.IBaseDataObject;
import emissary.place.ServiceProviderPlace;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static emissary.core.constants.Configurations.END_FORM;
import static emissary.core.constants.Configurations.NEW_FORM;

/**
 * Sample place that receives matching records together through {@link #processHeavyDutyBatch(List)}.
 *
 * A real place can replace the per-record transformation below with one bulk database or service request. It must return
 * one sprouts list for each input payload, in the same order.
 */
public class BatchToUpperPlace extends ServiceProviderPlace {

    private String newForm = "UPPER_CASE";
    private String endForm = "FINI";

    public BatchToUpperPlace(String configInfo, String dir, String placeLoc) throws IOException {
        super(configInfo, dir, placeLoc);
        configurePlace();
    }

    public BatchToUpperPlace(String configInfo) throws IOException {
        super(configInfo, "TestBatchToUpperPlace.foo.com:8003");
        configurePlace();
    }

    private void configurePlace() {
        newForm = configG.findStringEntry(NEW_FORM, newForm);
        endForm = configG.findStringEntry(END_FORM, endForm);
    }

    @Override
    public List<List<IBaseDataObject>> processHeavyDutyBatch(List<IBaseDataObject> payloads) {
        List<List<IBaseDataObject>> sproutsByPayload = new ArrayList<>(payloads.size());
        for (IBaseDataObject payload : payloads) {
            byte[] data = payload.data();
            for (int i = 0; i < data.length; i++) {
                if (Character.isLowerCase((char) data[i])) {
                    data[i] = (byte) Character.toUpperCase((char) data[i]);
                }
            }

            payload.setCurrentForm(payload.transformHistory().size() < 10 ? newForm : endForm);
            sproutsByPayload.add(Collections.emptyList());
        }
        return sproutsByPayload;
    }
}
