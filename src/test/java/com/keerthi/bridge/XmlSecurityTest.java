package com.keerthi.bridge;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * SOAP means XML, and XML parsers have a documented way to read local files.
 *
 * An external entity in a DOCTYPE makes the parser fetch a URL and paste the
 * contents into the document. Point it at file:///etc/passwd and echo the
 * field back, and the response contains the file. Point it at an internal
 * address and the parser becomes a port scanner behind the firewall. This is
 * XXE, and it is on the OWASP list because default parser settings used to
 * allow it and plenty still do.
 *
 * Spring WS turns out to be safe here without any configuration: SAAJ runs
 * incoming messages through a RejectDoctypeSaxFilter, so a DOCTYPE is refused
 * outright and no parser ever gets the chance to expand the entity. I checked
 * the stack trace to confirm that is really the reason rather than a
 * coincidence.
 *
 * The test stays anyway. It is not asserting my configuration, it is asserting
 * the property, and the property is what survives a library upgrade.
 */
class XmlSecurityTest extends BridgeTestBase {

    private static final String XXE_ATTACK = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
              <soap:Body>
                <getProductRequest xmlns="http://keerthi.com/inventory">
                  <sku>&xxe;</sku>
                </getProductRequest>
              </soap:Body>
            </soap:Envelope>
            """;

    @Test
    void anExternalEntityDoesNotGetToReadTheFilesystem() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_XML);
        headers.add("SOAPAction", "");

        ResponseEntity<String> response = rest.postForEntity(
                url("/ws"), new HttpEntity<>(XXE_ATTACK, headers), String.class);

        String body = response.getBody() == null ? "" : response.getBody();

        // The file is not in the response, by any route.
        assertThat(body).doesNotContain("root:");
        assertThat(body).doesNotContain("/bin/");
        assertThat(body).doesNotContain("daemon:");

        // And it was not quietly accepted with an empty sku either.
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as("a document with a DOCTYPE should be refused, not processed")
                .isFalse();
    }
}
