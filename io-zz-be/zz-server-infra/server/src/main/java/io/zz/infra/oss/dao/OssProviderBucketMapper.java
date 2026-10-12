package io.zz.infra.oss.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.oss.entity.OssProviderBucket;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OssProviderBucketMapper extends BaseMapper<OssProviderBucket> {
}
