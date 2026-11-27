package com.orientation.orientationapp.storage.service;
import org.junit.jupiter.api.Test;
import java.io.*;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.core.ResponseInputStream;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class S3ObjectStorageTest {
 @Test void boundedReadUsesPrivateBucketAndMapsMissingObject()throws Exception {
  var client=mock(S3Client.class);var service=new S3ObjectStorage(client,"private-test");
  var request=GetObjectRequest.builder().bucket("private-test").key("object").build();
  when(client.getObject(request)).thenReturn(new ResponseInputStream<>(GetObjectResponse.builder().contentLength(3L).build(),new ByteArrayInputStream(new byte[]{1,2,3})));
  assertArrayEquals(new byte[]{1,2,3},service.read("object",10));
  verify(client).getObject(request);
  when(client.getObject(request)).thenThrow(NoSuchKeyException.builder().statusCode(404).build());
  assertThrows(java.nio.file.NoSuchFileException.class,()->service.read("object",10));
 }
 @Test void oversizedObjectIsRejectedEvenWithoutTrustingDeclaredLength(){
  var client=mock(S3Client.class);var service=new S3ObjectStorage(client,"private-test");
  when(client.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(GetObjectResponse.builder().build(),new ByteArrayInputStream(new byte[11])));
  var error=assertThrows(ResponseStatusException.class,()->service.read("object",10));
  assertEquals(413,error.getStatusCode().value());
 }
 @Test void deniedAccessIsNotReportedAsAMissingFile(){
  var client=mock(S3Client.class);var service=new S3ObjectStorage(client,"private-test");
  when(client.headObject(any(HeadObjectRequest.class))).thenThrow(S3Exception.builder().statusCode(403).message("sensitive upstream details").build());
  var error=assertThrows(ResponseStatusException.class,()->service.exists("object"));
  assertEquals(503,error.getStatusCode().value());assertFalse(error.getReason().contains("sensitive"));
 }
}
