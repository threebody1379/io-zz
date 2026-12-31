package io.zz.sns.im.processor.message;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 审计分页：只按会话取原始消息，不套用账号删除水位、撤回过滤与群成员校验 */
@Component
@RequiredArgsConstructor
public class AuditPageMessageProcessor implements ImMessageProcessor {

    private final ImMessageMapper messageMapper;
    private final BeanConverter beanConverter;

    @Override
    public ImMessageAction action() {
        return ImMessageAction.AUDIT_PAGE;
    }

    @Override
    public Object process(Object... args) {
        return page((ImMessageService.PageReq) args[0]);
    }

    public IPage<ImMessageService.MessageDTO> page(ImMessageService.PageReq req) {
        if (org.springframework.util.CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__ASC"));
        }
        return messageMapper.selectPage(PageConverter.toMybatis(req, Message.class), req.toQueryWrapper())
                .convert(beanConverter::fromMessage);
    }
}
