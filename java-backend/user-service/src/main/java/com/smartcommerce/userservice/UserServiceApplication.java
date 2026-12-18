package com.smartcommerce.userservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

@SpringBootApplication
@ConfigurationPropertiesScan
public class UserServiceApplication {

    public static void main(String[] args) {
        // The PostgreSQL JDBC driver sends the JVM default zone to the server. Some host
        // defaults (e.g. Windows' legacy "Asia/Calcutta") are rejected by PostgreSQL, so the
        // service always runs in UTC; timestamps are stored as timestamptz anyway.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(UserServiceApplication.class, args);
    }
}
