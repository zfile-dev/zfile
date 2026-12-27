package im.zhaojun.zfile.module.log.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;
import java.util.Map;

@Mapper
public interface LogStatsMapper {

    @Select("""
            <script>
            select
            <choose>
                <when test="group == 'total'">'total' as bucket</when>
                <when test="group == 'file'">storage_key, path</when>
                <when test="group == 'ip'">ip</when>
                <when test="group == 'username'">username</when>
                <when test="_databaseId == 'sqlite'">
                    strftime(<choose><when test="group == 'hour'">'%Y-%m-%d %H:00'</when><otherwise>'%Y-%m-%d'</otherwise></choose>,
                             create_time / 1000, 'unixepoch', 'localtime')
                </when>
                <when test="_databaseId == 'postgresql'">
                    to_char(create_time, <choose><when test="group == 'hour'">'YYYY-MM-DD HH24:00'</when><otherwise>'YYYY-MM-DD'</otherwise></choose>)
                </when>
                <otherwise>
                    date_format(create_time, <choose><when test="group == 'hour'">'%Y-%m-%d %H:00'</when><otherwise>'%Y-%m-%d'</otherwise></choose>)
                </otherwise>
            </choose>
            <if test="group == 'day' or group == 'hour'">as bucket</if>, count(*) as hits
            <choose>
                <when test="source == 'download'">
                    from download_log where (download_type is null or download_type != 'preview')
                    <if test="storageKey != null">and storage_key = #{storageKey}</if>
                    <if test="group == 'file'">and path is not null and path != ''</if>
                </when>
                <otherwise>
                    from login_log where result != #{success}
                </otherwise>
            </choose>
            <if test="start != null">and create_time &gt;= #{start}</if>
            <if test="end != null">and create_time &lt; #{end}</if>
            <if test="group == 'ip'">and ip is not null and ip != ''</if>
            <if test="group == 'day' or group == 'hour'">and create_time is not null</if>
            <if test="group != 'total'">
                group by 1 <if test="group == 'file'">, 2</if>
                order by
                <choose>
                    <when test="group == 'day' or group == 'hour'">bucket desc</when>
                    <otherwise>hits desc, 1 <if test="group == 'file'">, 2</if></otherwise>
                </choose>
            </if>
            limit #{limit}
            </script>
            """)
    List<Map<String, Object>> aggregate(@Param("source") String source, @Param("group") String group,
                                        @Param("start") Date start, @Param("end") Date end,
                                        @Param("storageKey") String storageKey, @Param("success") String success,
                                        @Param("limit") int limit);

}