package com.sloth.browser;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

/** Build-time decisions: the default DNS mode and the release certificate. */
public class BuildDecisionsTest {
    private void check(String name) throws Exception {
        File root = new File("..").getCanonicalFile();
        if (!new File(root, "tools/build.sh").isFile()) {
            root = new File(".").getCanonicalFile();
        }
        Process p = new ProcessBuilder("python3", "-B", "tests/python/test_build_decisions.py",
                "BuildDecisions." + name)
                .directory(root)
                .redirectErrorStream(true)
                .start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = p.getInputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        }
        p.waitFor(60, TimeUnit.SECONDS);
        assertEquals(new String(out.toByteArray(), StandardCharsets.UTF_8), 0, p.exitValue());
    }

    @Test public void newInstallsDefaultToDeviceDns() throws Exception {
        check("test_new_installs_default_to_device_dns");
    }
    @Test public void savedDnsSettingsAndControlDOptionAreUnchanged() throws Exception {
        check("test_saved_settings_and_control_d_option_are_unchanged");
    }
    @Test public void unexpectedDnsCodeIsRefused() throws Exception {
        check("test_unexpected_or_missing_dex_is_refused");
    }
    @Test public void shipGateChecksDefaultDns() throws Exception {
        check("test_ship_gate_checks_default_dns");
    }
    @Test public void releaseCertificateIsAccepted() throws Exception {
        check("test_release_certificate_is_accepted");
    }
    @Test public void formerReleaseCertificateIsRefused() throws Exception {
        check("test_former_release_certificate_is_refused");
    }
    @Test public void releaseDocsAndWorkflowNameCurrentCertificate() throws Exception {
        check("test_release_docs_and_workflow_name_current_certificate");
    }
}
