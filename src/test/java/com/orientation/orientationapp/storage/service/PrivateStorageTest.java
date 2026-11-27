package com.orientation.orientationapp.storage.service;
import com.orientation.orientationapp.storage.config.StorageConfig;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.*;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import static org.junit.jupiter.api.Assertions.*;
class PrivateStorageTest {
 @TempDir Path directory;
 static class Remote implements RemoteObjectStorage {
  final Map<String,byte[]> files=new HashMap<>();boolean fail;
  public void put(String key,Path file,String type){if(fail)throw new IllegalStateException("Unavailable");try{files.put(key,Files.readAllBytes(file));}catch(IOException e){throw new UncheckedIOException(e);}}
  public byte[] read(String key,long max)throws IOException{if(!files.containsKey(key))throw new NoSuchFileException("object");return files.get(key);}
  public boolean exists(String key){return files.containsKey(key);}
  public void delete(String key){files.remove(key);}
 }
 StorageServiceImpl storage(Path dir,Remote remote){
  var cfg=new StorageConfig();cfg.setUploadDir(dir.toString());cfg.setAllowedTypes("application/pdf");cfg.setMaxSize(1024);
  var service=new StorageServiceImpl(cfg);ReflectionTestUtils.setField(service,"remote",remote);ReflectionTestUtils.setField(service,"provider","s3");service.init();return service;
 }
 MockMultipartFile pdf(){return new MockMultipartFile("file","original.pdf","application/pdf","%PDF-test".getBytes());}
 @Test void sourceSurvivesLossOfLocalStorageAndCanBeErased()throws Exception{
  var remote=new Remote();var first=storage(directory.resolve("first"),remote);String key=first.store(pdf());
  assertFalse(Files.exists(first.load(key)));assertTrue(first.exists(key));
  var restarted=storage(directory.resolve("second"),remote);
  assertArrayEquals(pdf().getBytes(),restarted.readBytes(key));
  restarted.delete(key);assertFalse(restarted.exists(key));
  assertThrows(NoSuchFileException.class,()->restarted.readBytes(key));
 }
 @Test void failedUploadDoesNotReturnAReferenceOrKeepStagingFile()throws Exception{
  var remote=new Remote();remote.fail=true;var service=storage(directory,remote);
  assertThrows(IllegalStateException.class,()->service.store(pdf()));
  try(var files=Files.list(directory)){assertEquals(0,files.count());}
 }
 @Test void databaseRollbackRemovesNewRemoteObject(){
  var remote=new Remote();var service=storage(directory,remote);
  TransactionSynchronizationManager.initSynchronization();
  try{String key=service.store(pdf());assertTrue(remote.exists(key));
   for(var callback:TransactionSynchronizationManager.getSynchronizations())callback.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
   assertFalse(remote.exists(key));
  }finally{TransactionSynchronizationManager.clearSynchronization();}
 }
 @Test void invalidReferencesNeverReachRemoteStorage(){
  var remote=new Remote();var service=storage(directory,remote);
  assertThrows(RuntimeException.class,()->service.readBytes("../secret.pdf"));
  assertThrows(RuntimeException.class,()->service.delete("../secret.pdf"));
 }
}
