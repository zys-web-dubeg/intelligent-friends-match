package com.ithuangma.java.ai.langchain4j.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ithuangma.java.ai.langchain4j.entity.TeamTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TeamTaskMapper extends BaseMapper<TeamTask> {
    @Select("""
            SELECT id, team_id AS teamId, title, description, assignee_id AS assigneeId,
                   due_time AS dueTime, status, creator_id AS creatorId,
                   create_time AS createTime, update_time AS updateTime
            FROM team_task
            WHERE team_id = #{teamId} AND id = #{taskId}
            FOR UPDATE
            """)
    TeamTask selectForUpdate(@Param("teamId") Long teamId, @Param("taskId") Long taskId);
}
