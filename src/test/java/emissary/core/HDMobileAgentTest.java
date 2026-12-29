package emissary.core;

import emissary.directory.DirectoryEntry;
import emissary.place.IServiceProviderPlace;
import emissary.place.ServiceProviderPlace;
import emissary.test.core.junit5.UnitTest;

import jakarta.annotation.Nullable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 *
 */
class HDMobileAgentTest extends UnitTest {

    public HDMobileAgentTest() {}

    @Test
    void testAtPlaceHDNull() throws Exception {
        final SimplePlace place = new SimplePlace("emissary.core.FakePlace.cfg");
        ArrayList<IBaseDataObject> children = new ArrayList<>();
        IBaseDataObject ibdo = DataObjectFactory.getInstance(new byte[] {}, "testFile", "someFormFileType");
        children.add(ibdo);
        children.add(null);
        place.setReturnCollection(children);
        HDMobileAgent ma = new HDMobileAgent();
        List<IBaseDataObject> ret = ma.atPlaceHD(place, Collections.emptyList());
        assertEquals(1, ret.size());

        children.clear();
        children.add(ibdo);
        children.add(ibdo);
        ret = ma.atPlaceHD(place, Collections.emptyList());
        assertEquals(2, ret.size());
    }

    @Test
    void testAddPayloadBackfillsTld() {
        final HDMobileAgent agent = new HDMobileAgent();
        final IBaseDataObject root = DataObjectFactory.getInstance(new byte[] {}, "testFile");
        agent.addPayload(root);

        assertNull(root.getTld());

        final IBaseDataObject child = DataObjectFactory.getInstance(new byte[] {}, "testFile-att-1");
        final IBaseDataObject grandchild = DataObjectFactory.getInstance(new byte[] {}, "testFile-att-1-att-1");
        agent.addPayload(List.of(child, grandchild));

        assertSame(root, child.getTld());
        assertSame(root, grandchild.getTld());
        assertNull(root.getTld());
    }

    @Test
    void testAddPayloadKeepsExistingTld() {
        final HDMobileAgent agent = new HDMobileAgent();
        final IBaseDataObject root = DataObjectFactory.getInstance(new byte[] {}, "testFile");
        agent.addPayload(root);

        final IBaseDataObject actualTld = DataObjectFactory.getInstance(new byte[] {}, "otherFile");
        final IBaseDataObject child = DataObjectFactory.getInstance(new byte[] {}, "testFile-att-1", "", actualTld);
        agent.addPayload(child);

        assertSame(actualTld, child.getTld());
        assertNotSame(root, child.getTld());
    }

    @Test
    void hdAgentGroupsSiblingPayloadsByFileType() throws Exception {
        SimplePlace place = new SimplePlace("emissary.core.FakePlace.cfg");
        IBaseDataObject first = DataObjectFactory.getInstance(new byte[0], "first.bin", "COMMON_FORM", "TYPE_A");
        IBaseDataObject second = DataObjectFactory.getInstance(new byte[0], "second.bin", "COMMON_FORM", "TYPE_A");
        IBaseDataObject differentType = DataObjectFactory.getInstance(new byte[0], "third.bin", "COMMON_FORM", "TYPE_B");
        RecordingAgent agent = new RecordingAgent();

        agent.processAt(place, List.of(first, second, differentType));

        assertEquals(2, agent.batches.size());
        assertEquals(2, agent.batches.getFirst().size());
        assertSame(first, agent.batches.getFirst().get(0));
        assertSame(second, agent.batches.getFirst().get(1));
        assertEquals(1, agent.batches.get(1).size());
        assertSame(differentType, agent.batches.get(1).getFirst());
    }

    static final class SimplePlace extends ServiceProviderPlace {

        private List<IBaseDataObject> children = Collections.emptyList();

        public SimplePlace(String configInfo) throws IOException {
            super(configInfo, "SimplePlace.www.example.com:8001");
        }

        void setReturnCollection(List<IBaseDataObject> children) {
            this.children = children;
        }

        @Override
        public List<IBaseDataObject> agentProcessHeavyDuty(List<IBaseDataObject> payloadListArg) {
            return children;
        }


    }

    private static final class RecordingAgent extends HDMobileAgent {
        private final List<List<IBaseDataObject>> batches = new ArrayList<>();
        private IServiceProviderPlace place;
        private boolean differentTypeSelected;

        void processAt(IServiceProviderPlace place, List<IBaseDataObject> payloads) {
            this.place = place;
            addPayload(payloads);
            setProcessFirstPlace(true);
            agentControl(place);
        }

        @Override
        @Nullable
        protected DirectoryEntry getNextKey(IServiceProviderPlace place, IBaseDataObject payload) {
            if (!differentTypeSelected && "TYPE_B".equals(payload.getFileType())) {
                differentTypeSelected = true;
                return new LocalDirectoryEntry(this.place);
            }
            return null;
        }

        @Override
        protected List<IBaseDataObject> atPlaceHD(IServiceProviderPlace place, List<IBaseDataObject> payloads) {
            batches.add(new ArrayList<>(payloads));
            return Collections.emptyList();
        }

        @Override
        protected void logAgentCompletion() {
            // The test only exercises first-place batch selection.
        }
    }

    private static final class LocalDirectoryEntry extends DirectoryEntry {
        private final IServiceProviderPlace targetPlace;

        LocalDirectoryEntry(IServiceProviderPlace targetPlace) {
            super(targetPlace.getDirectoryEntry().getKey());
            this.targetPlace = targetPlace;
        }

        @Override
        public boolean isLocal() {
            return true;
        }

        @Override
        public IServiceProviderPlace getLocalPlace() {
            return targetPlace;
        }
    }
}
