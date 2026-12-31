package io.zz.iam.permission.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.iam.permission.entity.Resource;
import org.apache.ibatis.annotations.Mapper;

/**
 * 资源Mapper
 */
@Mapper
public interface ResourceMapper extends BaseMapper<Resource> {
}
