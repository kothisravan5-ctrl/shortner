package com.assignment.shortener.config;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.springframework.web.context.support.XmlWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;

import java.io.File;

/**
 * Application entry point. This is the hand-rolled equivalent of Spring
 * Boot's {@code SpringApplication.run(...)}: it starts an embedded
 * Tomcat, wires a Spring {@link XmlWebApplicationContext} from
 * spring-mvc-config.xml, and registers Spring MVC's
 * {@link DispatcherServlet} against it -- all programmatically, no
 * web.xml deployment descriptor. What Spring Boot's starter would add on
 * top of this that isn't reproduced here: auto-configuration (deciding
 * what beans to register based on what's on the classpath), externalized
 * application.properties/yml binding via @ConfigurationProperties, and
 * Actuator. See README for the full list of what's a deliberate,
 * documented substitution versus what's genuinely the same Spring
 * Framework machinery Boot itself sits on top of.
 */
public final class Application {

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getProperty("server.port", "8080"));

        Tomcat tomcat = new Tomcat();
        tomcat.setPort(port);
        tomcat.setBaseDir(System.getProperty("java.io.tmpdir"));
        tomcat.getConnector(); // forces connector initialization before addContext

        File docBase = new File(".");
        Context context = tomcat.addContext("", docBase.getAbsolutePath());

        XmlWebApplicationContext appContext = new XmlWebApplicationContext();
        appContext.setConfigLocation("classpath:spring-mvc-config.xml");

        DispatcherServlet dispatcherServlet = new DispatcherServlet(appContext);
        Tomcat.addServlet(context, "dispatcherServlet", dispatcherServlet);
        context.addServletMappingDecoded("/", "dispatcherServlet");

        tomcat.start();
        System.out.println("URL shortener (Spring MVC on embedded Tomcat) listening on http://localhost:" + port);
        tomcat.getServer().await();
    }
}
