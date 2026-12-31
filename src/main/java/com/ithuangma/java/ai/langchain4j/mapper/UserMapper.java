package com.ithuangma.java.ai.langchain4j.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ithuangma.java.ai.langchain4j.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<User> {
    @Update("UPDATE sys_user SET online_status = CASE WHEN online_status = 'invisible' "
            + "THEN online_status ELSE #{status} END, last_active_time = #{activeTime} WHERE id = #{userId} "
            + "AND COALESCE(NULLIF(TRIM(account_status), ''), 'active') = 'active'")
    int updatePresence(@Param("userId") Long userId, @Param("status") String status,
                       @Param("activeTime") LocalDateTime activeTime);

    @Select("SELECT * FROM sys_user WHERE id = #{userId} FOR UPDATE")
    User lockAccount(@Param("userId") Long userId);

    @Update("UPDATE sys_user SET password = #{newPasswordHash}, token_version = COALESCE(token_version, 0) + 1, "
            + "update_time = CURRENT_TIMESTAMP WHERE id = #{userId} AND password = #{currentPasswordHash} "
            + "AND COALESCE(token_version, 0) = #{tokenVersion} "
            + "AND COALESCE(NULLIF(TRIM(account_status), ''), 'active') = 'active'")
    int updatePasswordAndVersion(@Param("userId") Long userId,
                                 @Param("currentPasswordHash") String currentPasswordHash,
                                 @Param("newPasswordHash") String newPasswordHash,
                                 @Param("tokenVersion") Long tokenVersion);

    @Select("SELECT team.id FROM team_profile team JOIN team_member_relation membership "
            + "ON membership.team_id = team.id WHERE membership.user_id = #{userId} "
            + "AND membership.role IN ('admin', 'owner', 'creator') ORDER BY team.id FOR UPDATE")
    List<Long> lockOwnedTeamIds(@Param("userId") Long userId);

    @Select("SELECT user_id FROM team_member_relation WHERE team_id = #{teamId} "
            + "AND user_id != #{userId} LIMIT 1 FOR UPDATE")
    Long lockOtherTeamMember(@Param("teamId") Long teamId, @Param("userId") Long userId);

    @Update("UPDATE sys_user SET account_status = 'deactivated', online_status = 'offline', "
            + "token_version = COALESCE(token_version, 0) + 1, update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{userId} AND password = #{currentPasswordHash} "
            + "AND COALESCE(token_version, 0) = #{tokenVersion} "
            + "AND COALESCE(NULLIF(TRIM(account_status), ''), 'active') = 'active'")
    int deactivateAccount(@Param("userId") Long userId,
                           @Param("currentPasswordHash") String currentPasswordHash,
                           @Param("tokenVersion") Long tokenVersion);
}
