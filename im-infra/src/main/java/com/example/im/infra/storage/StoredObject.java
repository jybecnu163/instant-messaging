package com.example.im.infra.storage;

public class StoredObject {

    private final String objectKey;
    private final String url;
    private final long size;
    private final String contentType;

    public StoredObject(String objectKey, String url, long size, String contentType) {
        this.objectKey = objectKey;
        this.url = url;
        this.size = size;
        this.contentType = contentType;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public String getUrl() {
        return url;
    }

    public long getSize() {
        return size;
    }

    public String getContentType() {
        return contentType;
    }
}
