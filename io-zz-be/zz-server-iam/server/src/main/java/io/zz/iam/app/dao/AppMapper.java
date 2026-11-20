package io.zz.iam.app.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.mybatisplus.plugins.tenant.IgnoreTenantSelect;
import io.zz.iam.app.entity.App;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

/**
 * 应用Mapper
 */
@Mapper
public interface AppMapper extends BaseMapper<App> {

    @IgnoreTenantSelect
    @Select("select * from iam_app where code = #{code}")
    @Results({
            @Result(column = "allow_login_types", property = "allowLoginTypes", typeHandler = Jackson3TypeHandler.class)
    })
    App getByCode(String code);
}
