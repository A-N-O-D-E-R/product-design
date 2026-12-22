package com.anode.designer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class DesignerApplication {

    public static void main(String[] args) {
        // Pure IPv4 socket: WSL2's localhost relay does not follow an IPv4-mapped IPv6 socket (::ffff:127.0.0.1).
        System.setProperty("java.net.preferIPv4Stack", "true");
        SpringApplication.run(DesignerApplication.class, args);
    }
}
