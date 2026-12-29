package com.ithuangma.java.ai.langchain4j.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ithuangma.java.ai.langchain4j.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface UserMapper extends BaseMapper<User> {
    @Update("UPDATE sys_user SET online_status = CASE WHEN online_status = 'invisible' "
            + "THEN online_status ELSE #{status} END, last_active_time = #{activeTime} WHERE id = #{userId}")
    int updatePresence(@Param("userId") Long userId, @Param("status") String status,
                       @Param("activeTime") LocalDateTime activeTime);
}
