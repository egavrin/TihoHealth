package app.tiho.health.study;

import android.app.Application;
import android.content.Context;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.io.IOException;

/** Only in the isolated test variant. Refuse real keys and all external endpoints. */
public final class TestApplication extends Application {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        final boolean smoke = "app.tiho.health.smoke".equals(base.getPackageName());
        if (!smoke && !"app.tiho.health.study".equals(base.getPackageName())) {
            throw new IllegalStateException("Test transport cannot run in this package");
        }
        URL.setURLStreamHandlerFactory(protocol -> !"https".equals(protocol) ? null :
            new URLStreamHandler() {
                @Override protected URLConnection openConnection(URL url) throws IOException {
                    if (!url.getHost().equals("api.openai.com") ||
                        !java.util.Set.of("/v1/models","/v1/responses","/v1/audio/transcriptions").contains(url.getPath())) {
                        throw new IOException("External requests are disabled during the study");
                    }
                    return new URL("http://127.0.0.1:" + (smoke ? "18742" : "18739") + url.getPath()).openConnection();
                }
            });
    }
}
