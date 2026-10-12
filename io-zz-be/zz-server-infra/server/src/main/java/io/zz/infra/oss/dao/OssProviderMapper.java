package io.zz.infra.oss.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.infra.oss.entity.OssProvider;
import io.zz.support.dao.mybatisplus.plugins.tenant.IgnoreTenantSelect;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OssProviderMapper extends BaseMapper<OssProvider> {

    /**
     * 手写 @Select 不走 MP 自动 resultMap，故需显式声明 config 列的 Jackson3TypeHandler，
     * 否则 JSON 文本无法反序列化为 Map（config 会为 null）。其余列走自动映射。
     */
    @IgnoreTenantSelect
    @Select("select * from oss_provider where type='LOCAL' and status='ENABLE'")
    @Results({
        @Result(column = "config", property = "config", typeHandler = Jackson3TypeHandler.class)
    })
    List<OssProvider> listAllLocalProvider();
}
