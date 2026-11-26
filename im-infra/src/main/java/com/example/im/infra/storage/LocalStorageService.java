package com.example.im.infra.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Primary
@Service
public class LocalStorageService implements StorageService {

    @Value("${im.file.base-dir:./data/files}")
    private String baseDir;

    @Override
    public StoredObject save(String fileName, String contentType, byte[] bytes) {
        try {
            Path dir = Paths.get(baseDir);
            Files.createDirectories(dir);
            String extension = extensionOf(fileName);
            String objectKey = UUID.randomUUID().toString().replace("-", "") + extension;
            Path target = dir.resolve(objectKey);
            Files.write(target, bytes);
            return new StoredObject(objectKey, "/files/" + objectKey, bytes.length, contentType);
        } catch (IOException e) {
            throw new IllegalStateException("本地文件保存失败", e);
        }
    }

    private String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int index = fileName.lastIndexOf('.');
        return index > 0 ? fileName.substring(index) : "";
    }
}
