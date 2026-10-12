package io.zz.infra.email.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.email.entity.EmailLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EmailLogMapper extends BaseMapper<EmailLog> {
}
