package emissary.server.mvc;

import emissary.server.util.BaseResourcePathUtil;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.glassfish.jersey.server.mvc.Template;

import java.util.HashMap;
import java.util.Map;

/**
 * Renders the output debug form. The form posts directly to the output evaluation API.
 */
@Path("")
// context is emissary
public class OutputDebugAction {

    @GET
    @Path("/OutputDebug.action")
    @Produces(MediaType.TEXT_HTML)
    @Template(name = "/output_debug")
    public Map<String, String> outputDebug() {
        Map<String, String> model = new HashMap<>();
        model.put("baseResourcePath", BaseResourcePathUtil.getBaseResourcePath());
        return model;
    }
}
