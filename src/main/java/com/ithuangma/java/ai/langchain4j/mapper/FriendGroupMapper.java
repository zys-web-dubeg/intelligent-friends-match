package com.ithuangma.java.ai.langchain4j.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ithuangma.java.ai.langchain4j.entity.FriendGroup;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface FriendGroupMapper extends BaseMapper<FriendGroup> {
    @Select("SELECT id FROM sys_user WHERE id = #{ownerId} FOR UPDATE")
    Long lockOwner(@Param("ownerId") Long ownerId);

    @Select("""
            SELECT id, owner_id AS ownerId, name, sort_order AS sortOrder,
                   is_default AS isDefault, default_key AS defaultKey
            FROM friend_group
            WHERE owner_id = #{ownerId}
            ORDER BY id
            FOR UPDATE
            """)
    List<FriendGroup> lockGroupsByOwner(@Param("ownerId") Long ownerId);

    @Select("""
            SELECT id FROM friend_group
            WHERE owner_id = #{ownerId} AND name = #{name}
            FOR UPDATE
            """)
    Long findNameForUpdate(@Param("ownerId") Long ownerId, @Param("name") String name);

    @Update("""
            UPDATE friend_group SET name = #{name}
            WHERE id = #{groupId} AND owner_id = #{ownerId} AND is_default = 0
            """)
    int renameCustomGroup(@Param("ownerId") Long ownerId, @Param("groupId") Long groupId,
                          @Param("name") String name);

    @Delete("""
            DELETE FROM friend_group
            WHERE id = #{groupId} AND owner_id = #{ownerId} AND is_default = 0
            """)
    int deleteCustomGroup(@Param("ownerId") Long ownerId, @Param("groupId") Long groupId);
}
