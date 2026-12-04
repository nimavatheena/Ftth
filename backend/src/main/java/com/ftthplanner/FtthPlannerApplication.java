package com.ftthplanner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

// UserDetailsServiceAutoConfiguration is excluded so Spring doesn't create an
// in-memory user with a generated password; real users come from the DB (phase 2).
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class FtthPlannerApplication {

    public static void main(String[] args) {
        SpringApplication.run(FtthPlannerApplication.class, args);
    }
}
