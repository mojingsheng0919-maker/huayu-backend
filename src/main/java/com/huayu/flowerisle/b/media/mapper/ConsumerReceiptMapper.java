package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ConsumerReceiptMapper extends BaseMapper<ConsumerReceiptEntity> {

    @Select(
            """
            SELECT * FROM consumer_receipt WHERE consumer = #{consumer} AND event_id = #{eventId}
            """)
    ConsumerReceiptEntity findByEvent(
            @Param("consumer") String consumer, @Param("eventId") String eventId);
}

