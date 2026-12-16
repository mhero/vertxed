package com.mac.rx.config;

import com.mongodb.MongoClientSettings;
import com.mongodb.ServerAddress;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MongoConfigTest {

    @Test
    void testConfig() {
        MongoConfig mongoConfig = new MongoConfig("mongodb://localhost:27017", "testdb");
        MongoClientSettings settings = mongoConfig.clientSettings();

        assertEquals("testdb", mongoConfig.database());
        assertEquals(List.of(new ServerAddress("localhost", 27017)), settings.getClusterSettings().getHosts());
    }

    @Test
    void testConfigWithDifferentValues() {
        MongoConfig mongoConfig = new MongoConfig("mongodb://pe-mongodb:27017", "vertxd");
        MongoClientSettings settings = mongoConfig.clientSettings();

        assertEquals("vertxd", mongoConfig.database());
        assertEquals(List.of(new ServerAddress("pe-mongodb", 27017)), settings.getClusterSettings().getHosts());
    }
}
