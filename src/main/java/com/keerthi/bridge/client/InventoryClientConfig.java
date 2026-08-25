package com.keerthi.bridge.client;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.transport.http.ClientHttpRequestMessageSender;

@Configuration
public class InventoryClientConfig {

    @Bean
    public Jaxb2Marshaller inventoryMarshaller() {
        Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
        marshaller.setContextPath("com.keerthi.bridge.generated");
        return marshaller;
    }

    @Bean
    public WebServiceTemplate inventoryTemplate(
            Jaxb2Marshaller marshaller,
            @Value("${inventory.url}") String url,
            @Value("${inventory.connect-timeout:2s}") Duration connectTimeout,
            @Value("${inventory.read-timeout:3s}") Duration readTimeout) {

        // The single most important thing on this page.
        //
        // A WebServiceTemplate with no message sender configured gets default
        // timeouts of zero, and zero means wait forever. A vendor that stops
        // answering but keeps the socket open then holds one of your request
        // threads per call until every thread is gone, and your service is
        // down because of an outage in someone else's.
        //
        // It never shows up in testing, because a broken vendor in testing
        // refuses the connection quickly. The one that takes you down accepts
        // it and says nothing.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) connectTimeout.toMillis());
        factory.setReadTimeout((int) readTimeout.toMillis());

        WebServiceTemplate template = new WebServiceTemplate();
        template.setMarshaller(marshaller);
        template.setUnmarshaller(marshaller);
        template.setDefaultUri(url);
        template.setMessageSender(new ClientHttpRequestMessageSender(factory));
        return template;
    }
}
