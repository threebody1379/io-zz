package io.zz.infra.oss.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.oss.entity.OssFile;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OssFileMapper extends BaseMapper<OssFile> {
}
