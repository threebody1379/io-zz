package io.zz.infra.sms.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.sms.entity.SmsProvider;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SmsProviderMapper extends BaseMapper<SmsProvider> {
}
