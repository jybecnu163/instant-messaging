package com.example.im.infra.storage;

public interface StorageService {

    StoredObject save(String fileName, String contentType, byte[] bytes);
}
