package io.zz.support.common.cloud;

import io.zz.support.common.cloud.vo.OplogVO;

import java.util.List;

/**
 * 用于向infra服务上报请求日志
 */
public interface OplogClient {

    void report(OplogVO oplog);


    interface OplogConsumer {
        void consume(List<OplogVO> logs);
    }
}
