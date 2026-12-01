package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class SyncMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final ImMessageSupport support;
    private final BeanConverter beanConverter;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.SYNC;
    }

    @Override
    public Object process(Object... args) {
        return sync((ImMessageService.SyncReq) args[0]);
    }

    /**
     * 按消息 ID 游标增量同步；游标不是已读水位，且同时受同步天数与单次条数限制。
     * 删除与撤回过滤在查询条件末尾叠加，保证所有读取入口语义一致。
     */
    public List<ImMessageService.MessageDTO> sync(ImMessageService.SyncReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "同步请求不能为空");
        WebOperator operator = support.operator(req.getOperator());
        support.checkConversation(req.getConversationId(), operator);
        QueryWrapper<Message> wrapper = Wrappers.<Message>query()
                .eq("conversation_id", req.getConversationId())
                .gt("id", req.getCursor() == null ? 0L : req.getCursor())
                .ge("send_time", LocalDateTime.now().minusDays(support.syncDays()))
                .orderByAsc("id")
                .last("limit " + support.syncLimit());
        support.applyFilters(wrapper, req.getConversationId(), operator.getOperatorId());
        List<ImMessageService.MessageDTO> result = messageMapper.selectList(wrapper).stream()
                .map(beanConverter::fromMessage).toList();
        support.assembleReadStatus(result, req.getConversationId(), operator.getOperatorId());
        return result;
    }
}
