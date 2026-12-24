package dev.livecaptions;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LiveCaptionsApplication {
    public static void main(String[] args) {
        SpringApplication.run(LiveCaptionsApplication.class, args);
    }
}
