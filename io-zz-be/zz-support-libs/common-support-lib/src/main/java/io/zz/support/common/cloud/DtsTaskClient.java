package io.zz.support.common.cloud;

import lombok.*;

import java.time.LocalDateTime;

public interface DtsTaskClient {

    Long submit(SubmitReq req);

    void success(SuccessReq req);

    void fail(FailReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SubmitReq{
        /**
         * 业务场景（如 account_import）
         */
        String scene;
        /**
         * 任务类型
         */
        DtsTaskConsumer.Type type;
        /**
         * 文件名
         */
        String filename;
        /**
         * 文件下载地址
         */
        String url;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SuccessReq{
        Long id;
        /**
         * 文件下载地址
         */
        String url;
        /**
         * 数据行数
         */
        Integer rowCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FailReq{
        Long id;
        /**
         * 失败原因
         */
        String failMsg;
    }

    interface DtsTaskConsumer {
        /**
         * 写入（新增 / 更新）任务，返回任务 id。
         * 新增（req.id 为 null）时落库后由 server 生成 id 并返回；
         * 回写（带 id）时按 id 更新并返回原 id。
         */
        Long upsert(UpsertReq req);

        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        class UpsertReq {
            Long id;
            /**
             * 业务场景（如 account_import）
             */
            String scene;
            /**
             * 任务类型
             */
            Type type;
            /**
             * 任务状态（新增时缺省 PENDING）
             */
            Status status;
            /**
             * 文件名
             */
            String filename;
            /**
             * 文件下载地址
             */
            String url;
            /**
             * 失败原因
             */
            String failMsg;
            /**
             * 数据行数
             */
            Integer rowCount;
            /**
             * 结束时间
             */
            LocalDateTime endTime;

        }

        @Getter
        @AllArgsConstructor
        enum Type {
            IMPORT("导入"),
            EXPORT("导出");

            private final String desc;
        }

        @Getter
        @AllArgsConstructor
        enum Status {
            PROCESSING("处理中"),
            SUCCESS("成功"),
            FAIL("失败");

            private final String desc;
        }
    }

}
