package cn.zhiqi.kb;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
public class MinioStorage {
    private final MinioClient client;
    private final String bucket;

    public MinioStorage(
            @Value("${zhiqi.minio-endpoint}") String endpoint,
            @Value("${zhiqi.minio-access-key}") String accessKey,
            @Value("${zhiqi.minio-secret-key}") String secretKey,
            @Value("${zhiqi.minio-bucket}") String bucket
    ) {
        this.client = MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
        this.bucket = bucket;
    }

    @PostConstruct
    public void ensureBucket() throws Exception {
        boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
        if (!exists) {
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
    }

    public void put(String objectKey, InputStream in, long size, String contentType) throws Exception {
        client.putObject(
                PutObjectArgs.builder()
                        .bucket(bucket)
                        .object(objectKey)
                        .stream(in, size, -1)
                        .contentType(contentType == null ? "application/octet-stream" : contentType)
                        .build()
        );
    }

    public void remove(String objectKey) throws Exception {
        client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
    }
}
