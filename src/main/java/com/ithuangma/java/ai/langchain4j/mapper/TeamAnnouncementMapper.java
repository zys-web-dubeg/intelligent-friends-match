package com.ithuangma.java.ai.langchain4j.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ithuangma.java.ai.langchain4j.entity.TeamAnnouncement;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TeamAnnouncementMapper extends BaseMapper<TeamAnnouncement> {
    @Select("""
            SELECT id, team_id AS teamId, title, content, author_id AS authorId, pinned,
                   create_time AS createTime, update_time AS updateTime
            FROM team_announcement
            WHERE team_id = #{teamId} AND id = #{announcementId}
            FOR UPDATE
            """)
    TeamAnnouncement selectForUpdate(@Param("teamId") Long teamId,
                                     @Param("announcementId") Long announcementId);
}
