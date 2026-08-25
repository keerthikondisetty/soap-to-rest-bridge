package com.keerthi.bridge.legacy;

import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import java.util.List;
import org.springframework.ws.config.annotation.EnableWs;
import org.springframework.ws.config.annotation.WsConfigurerAdapter;
import org.springframework.ws.server.EndpointInterceptor;
import org.springframework.ws.soap.server.endpoint.interceptor.PayloadValidatingInterceptor;
import org.springframework.ws.transport.http.MessageDispatcherServlet;
import org.springframework.ws.wsdl.wsdl11.DefaultWsdl11Definition;
import org.springframework.xml.xsd.SimpleXsdSchema;
import org.springframework.xml.xsd.XsdSchema;

@EnableWs
@Configuration
public class WebServiceConfig extends WsConfigurerAdapter {

    @Bean
    public ServletRegistrationBean<MessageDispatcherServlet> messageDispatcherServlet(
            ApplicationContext context) {
        MessageDispatcherServlet servlet = new MessageDispatcherServlet();
        servlet.setApplicationContext(context);
        // So the WSDL is served at /ws/inventory.wsdl rather than needing a
        // separate route. Whoever integrates with this asks for the WSDL
        // first, and "email me the file" is not an integration story.
        servlet.setTransformWsdlLocations(true);
        return new ServletRegistrationBean<>(servlet, "/ws/*");
    }

    @Bean(name = "inventory")
    public DefaultWsdl11Definition inventoryWsdl(XsdSchema inventorySchema) {
        DefaultWsdl11Definition definition = new DefaultWsdl11Definition();
        definition.setPortTypeName("InventoryPort");
        definition.setLocationUri("/ws");
        definition.setTargetNamespace("http://keerthi.com/inventory");
        definition.setSchema(inventorySchema);
        return definition;
    }

    /**
     * Validates every incoming request against the XSD before an endpoint
     * method runs.
     *
     * Without this the schema is documentation. With it, a sku that does not
     * match the declared pattern comes back as a client fault from the XML
     * layer, and no handler code has to check for it. Both sides can read the
     * rule in the same file, which a null check in a service method does not
     * give you.
     *
     * Responses are validated too, deliberately. If a change here starts
     * emitting something the contract does not allow, this build finds out
     * rather than the consumer.
     */
    @Override
    public void addInterceptors(List<EndpointInterceptor> interceptors) {
        PayloadValidatingInterceptor validating = new PayloadValidatingInterceptor();
        validating.setXsdSchema(inventorySchema());
        validating.setValidateRequest(true);
        validating.setValidateResponse(true);
        interceptors.add(validating);
    }

    @Bean
    public XsdSchema inventorySchema() {
        return new SimpleXsdSchema(new ClassPathResource("xsd/inventory.xsd"));
    }
}
