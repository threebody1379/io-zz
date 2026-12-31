package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.Article;
import org.apache.ibatis.annotations.Mapper;

/**
 * SNS 文章单表 CRUD，直接复用 BaseMapper，不写 XML。
 */
@Mapper
public interface ArticleMapper extends BaseMapper<Article> {
}
