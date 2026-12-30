package com.ithuangma.java.ai.langchain4j.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ithuangma.java.ai.langchain4j.entity.FriendGroupMember;
import lombok.Data;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface FriendGroupMemberMapper extends BaseMapper<FriendGroupMember> {
    @Select("""
            SELECT id FROM pair_relation
            WHERE id = #{relationId} AND status = 'accepted'
              AND (from_user_id = #{ownerId} OR to_user_id = #{ownerId})
            FOR UPDATE
            """)
    Long lockAcceptedRelation(@Param("ownerId") Long ownerId, @Param("relationId") Long relationId);

    @Select("""
            SELECT membership.group_id AS groupId, COUNT(*) AS memberCount
            FROM friend_group_member membership
            INNER JOIN friend_group group_data
                ON group_data.id = membership.group_id AND group_data.owner_id = membership.owner_id
            INNER JOIN pair_relation relation_data ON relation_data.id = membership.relation_id
            WHERE membership.owner_id = #{ownerId} AND relation_data.status = 'accepted'
              AND (relation_data.from_user_id = #{ownerId} OR relation_data.to_user_id = #{ownerId})
            GROUP BY membership.group_id
            """)
    List<GroupMemberCount> countAcceptedMembers(@Param("ownerId") Long ownerId);

    @Select("""
            SELECT group_data.id
            FROM friend_group_member membership
            INNER JOIN friend_group group_data
                ON group_data.id = membership.group_id AND group_data.owner_id = membership.owner_id
            INNER JOIN pair_relation relation_data ON relation_data.id = membership.relation_id
            WHERE membership.owner_id = #{ownerId} AND membership.relation_id = #{relationId}
              AND relation_data.status = 'accepted'
              AND (relation_data.from_user_id = #{ownerId} OR relation_data.to_user_id = #{ownerId})
            ORDER BY group_data.sort_order, group_data.id
            """)
    List<Long> findGroupIdsForRelation(@Param("ownerId") Long ownerId,
                                       @Param("relationId") Long relationId);

    @Select("""
            SELECT relation_data.id
            FROM friend_group_member membership
            INNER JOIN friend_group group_data
                ON group_data.id = membership.group_id AND group_data.owner_id = membership.owner_id
            INNER JOIN pair_relation relation_data ON relation_data.id = membership.relation_id
            WHERE membership.owner_id = #{ownerId} AND membership.group_id = #{groupId}
              AND relation_data.status = 'accepted'
              AND (relation_data.from_user_id = #{ownerId} OR relation_data.to_user_id = #{ownerId})
            ORDER BY relation_data.id
            """)
    List<Long> findRelationIdsForGroup(@Param("ownerId") Long ownerId, @Param("groupId") Long groupId);

    @Delete("""
            DELETE FROM friend_group_member
            WHERE owner_id = #{ownerId} AND relation_id = #{relationId}
            """)
    int deleteByOwnerAndRelation(@Param("ownerId") Long ownerId, @Param("relationId") Long relationId);

    @Delete("""
            DELETE FROM friend_group_member
            WHERE relation_id = #{relationId}
            """)
    int deleteByRelationId(@Param("relationId") Long relationId);

    @Delete("""
            DELETE FROM friend_group_member
            WHERE owner_id = #{ownerId} AND group_id = #{groupId}
            """)
    int deleteByOwnerAndGroup(@Param("ownerId") Long ownerId, @Param("groupId") Long groupId);

    @Data
    class GroupMemberCount {
        private Long groupId;

        private Long memberCount;
    }
}
