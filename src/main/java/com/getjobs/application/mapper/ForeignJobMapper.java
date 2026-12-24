package com.getjobs.application.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.getjobs.application.entity.ForeignJobEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ForeignJobMapper extends BaseMapper<ForeignJobEntity> {
}
