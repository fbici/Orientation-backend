package com.orientation.orientationapp.storage.service;

import java.net.URI;
import java.nio.file.Path;
import java.io.*;
import java.time.Duration;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

/** Private objects: only the backend has credentials; no public URLs or ACLs. */
@Service
@ConditionalOnProperty(name="STORAGE_PROVIDER",havingValue="s3")
public class S3ObjectStorage implements RemoteObjectStorage {
 private final S3Client client;
 private final String bucket;
 @org.springframework.beans.factory.annotation.Autowired
 public S3ObjectStorage(Environment env) {
  bucket=required(env,"STORAGE_S3_BUCKET");
  var endpoint=URI.create(required(env,"STORAGE_S3_ENDPOINT"));
  if(!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost()==null
    || endpoint.getUserInfo()!=null || endpoint.getQuery()!=null || endpoint.getFragment()!=null)
   throw new IllegalStateException("STORAGE_S3_ENDPOINT must be an HTTPS service endpoint");
  client=S3Client.builder().endpointOverride(endpoint)
   .region(Region.of(required(env,"STORAGE_S3_REGION")))
   .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
    required(env,"STORAGE_S3_ACCESS_KEY_ID"),required(env,"STORAGE_S3_SECRET_ACCESS_KEY"))))
   .serviceConfiguration(software.amazon.awssdk.services.s3.S3Configuration.builder()
    .pathStyleAccessEnabled(true).chunkedEncodingEnabled(false).build())
   .requestChecksumCalculation(software.amazon.awssdk.core.checksums.RequestChecksumCalculation.WHEN_REQUIRED)
   .responseChecksumValidation(software.amazon.awssdk.core.checksums.ResponseChecksumValidation.WHEN_REQUIRED)
   .overrideConfiguration(c->c.apiCallTimeout(Duration.ofSeconds(60)).apiCallAttemptTimeout(Duration.ofSeconds(20)))
   .build();
 }
 S3ObjectStorage(S3Client client,String bucket){this.client=client;this.bucket=bucket;}
 private static String required(Environment env,String name){
  String value=env.getProperty(name);if(value==null || value.isBlank())throw new IllegalStateException(name+" is required");return value;
 }
 private ResponseStatusException unavailable(){return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Private storage unavailable");}
 public void put(String key,Path source,String type){
  try {client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(type).build(),RequestBody.fromFile(source));}
  catch(RuntimeException ex){throw unavailable();}
 }
 public byte[] read(String key,long maxSize) throws IOException {
  try(var in=client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build())) {
   Long length=in.response().contentLength();
   if(length!=null && length>maxSize)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Stored file exceeds size limit");
   var out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];long count=0;int n;
   while((n=in.read(buffer))!=-1){count+=n;if(count>maxSize)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Stored file exceeds size limit");out.write(buffer,0,n);}
   return out.toByteArray();
  } catch(S3Exception ex){if(ex.statusCode()==404)throw new java.nio.file.NoSuchFileException("private object");throw unavailable();}
  catch(software.amazon.awssdk.core.exception.SdkException ex){throw unavailable();}
 }
 public boolean exists(String key){
  try {client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());return true;}
  catch(S3Exception ex){if(ex.statusCode()==404)return false;throw unavailable();}
  catch(RuntimeException ex){throw unavailable();}
 }
 public void delete(String key){
  try{client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());}
  catch(RuntimeException ex){throw unavailable();}
 }
 @PreDestroy public void close(){client.close();}
}
