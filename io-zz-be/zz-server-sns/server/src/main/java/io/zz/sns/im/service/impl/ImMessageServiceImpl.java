package io.zz.sns.im.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.im.processor.message.ImMessageAction;
import io.zz.sns.im.processor.message.ImMessageProcessorRegistry;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 消息服务门面：只保留接口签名与事务边界，具体操作由 {@link ImMessageProcessorRegistry} 路由到处理器。
 */
@Service
@RequiredArgsConstructor
public class ImMessageServiceImpl implements ImMessageService {

    private final ImMessageProcessorRegistry registry;

    @Override
    public IPage<MessageDTO> page(PageReq req) {
        return registry.execute(ImMessageAction.PAGE, req);
    }

    @Override
    public IPage<MessageDTO> auditPage(PageReq req) {
        return registry.execute(ImMessageAction.AUDIT_PAGE, req);
    }

    @Override
    public List<MessageDTO> list(ListReq req) {
        return registry.execute(ImMessageAction.LIST, req);
    }

    @Override
    public List<MessageDTO> sync(SyncReq req) {
        return registry.execute(ImMessageAction.SYNC, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MessageDTO send(SendReq req) {
        return registry.execute(ImMessageAction.SEND, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public List<MessageDTO> forward(ForwardReq req) {
        return registry.execute(ImMessageAction.FORWARD, req);
    }

    @Override
    public MessageDTO requireAccessible(Long messageId, WebOperator operator) {
        return registry.execute(ImMessageAction.ACCESSIBLE, messageId, operator);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MessageDTO recall(RecallReq req) {
        return registry.execute(ImMessageAction.RECALL, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void delete(DeleteReq req) {
        registry.execute(ImMessageAction.DELETE, req);
    }

    @Override
    public List<MessageDTO> search(SearchReq req) {
        return registry.execute(ImMessageAction.SEARCH, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void clear(ClearReq req) {
        registry.execute(ImMessageAction.CLEAR, req);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void systemNotice(SystemNoticeReq req) {
        registry.execute(ImMessageAction.SYSTEM_NOTICE, req);
    }
}
