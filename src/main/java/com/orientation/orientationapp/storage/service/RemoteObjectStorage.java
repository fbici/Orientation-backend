package com.orientation.orientationapp.storage.service;
import java.nio.file.Path;
import java.io.IOException;
public interface RemoteObjectStorage {
 void put(String key,Path source,String contentType);
 byte[] read(String key,long maxSize) throws IOException;
 boolean exists(String key);
 void delete(String key);
}
