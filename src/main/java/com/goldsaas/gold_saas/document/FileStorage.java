package com.goldsaas.gold_saas.document;

import java.io.IOException;

public interface FileStorage {
    void store(String key, byte[] data) throws IOException;
    byte[] load(String key) throws IOException;
}