package io.zz.sns.im.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.im.entity.ConversationSetting;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ImConversationSettingMapper extends BaseMapper<ConversationSetting> {
}
