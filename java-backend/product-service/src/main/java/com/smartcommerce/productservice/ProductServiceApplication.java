package com.smartcommerce.productservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class ProductServiceApplication {
    public static void main(String[] args) {
        // The PostgreSQL JDBC driver sends the JVM default zone to the server. Some host
        // defaults (e.g. Windows' legacy "Asia/Calcutta") are rejected by PostgreSQL, so the
        // service always runs in UTC.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(ProductServiceApplication.class, args);
    }
}
