package com.mac.rx.config;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import org.bson.codecs.configuration.CodecRegistry;
import org.bson.codecs.pojo.PojoCodecProvider;

import static org.bson.codecs.configuration.CodecRegistries.fromProviders;
import static org.bson.codecs.configuration.CodecRegistries.fromRegistries;

public class MongoConfig {
    private final String connectionString;
    private final String mongoDb;

    public MongoConfig(String connectionString, String mongoDb) {
        this.connectionString = connectionString;
        this.mongoDb = mongoDb;
    }

    public String database() {
        return mongoDb;
    }

    /**
     * Client settings with POJO mapping enabled, so collections can be typed (e.g. MongoCollection&lt;Movie&gt;).
     */
    public MongoClientSettings clientSettings() {
        CodecRegistry registry = fromRegistries(
                MongoClientSettings.getDefaultCodecRegistry(),
                fromProviders(PojoCodecProvider.builder().automatic(true).build()));

        return MongoClientSettings.builder()
                .applyConnectionString(new ConnectionString(connectionString))
                .codecRegistry(registry)
                .build();
    }
}
