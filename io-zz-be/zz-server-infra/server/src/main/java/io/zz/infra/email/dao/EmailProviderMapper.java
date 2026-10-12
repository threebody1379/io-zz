package io.zz.infra.email.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.email.entity.EmailProvider;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EmailProviderMapper extends BaseMapper<EmailProvider> {
}
