package cn.zhiqi.kb;

public record IngestMessage(
        String taskId,
        String tenantId,
        String kbId,
        String docId,
        String filename,
        String objectKey,
        String traceId
) {
}
