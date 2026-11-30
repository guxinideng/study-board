package com.studyboard.mapper;

import com.studyboard.model.LessonDone;
import com.studyboard.model.LessonRow;
import org.apache.ibatis.annotations.*;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface BoardMapper {

    @Select("SELECT n, done_date FROM lesson_done ORDER BY n")
    List<LessonDone> listDone();

    /** 有就改日期，没有就新增 */
    @Insert("INSERT INTO lesson_done (n, done_date, updated_at) VALUES (#{n}, #{date}, NOW()) " +
            "ON DUPLICATE KEY UPDATE done_date = VALUES(done_date), updated_at = NOW()")
    void upsertDone(@Param("n") int n, @Param("date") LocalDate date);

    @Delete("DELETE FROM lesson_done WHERE n = #{n}")
    void deleteDone(int n);

    /** 课程目录里一段范围，带上是否学完 */
    @Select("SELECT l.n, l.title, l.duration, (d.n IS NOT NULL) AS done, d.done_date FROM lesson l " +
            "LEFT JOIN lesson_done d ON d.n = l.n WHERE l.n BETWEEN #{from} AND #{to} ORDER BY l.n")
    List<LessonRow> listLessons(@Param("from") int from, @Param("to") int to);

    @Select("SELECT v FROM board_setting WHERE k = #{k}")
    String getSetting(String k);

    @Insert("INSERT INTO board_setting (k, v) VALUES (#{k}, #{v}) ON DUPLICATE KEY UPDATE v = VALUES(v)")
    void putSetting(@Param("k") String k, @Param("v") String v);

    // ---- 改动时间 ----
    record Stamp(long changedAt, String device, long deviceAt) {
    }

    @org.apache.ibatis.annotations.Select("SELECT changed_at, device, device_at FROM change_stamp WHERE item = #{item}")
    Stamp getStamp(String item);

    @org.apache.ibatis.annotations.Insert("INSERT INTO change_stamp (item, changed_at, device, device_at) VALUES (#{item}, #{changedAt}, #{device}, #{deviceAt}) " +
            "ON DUPLICATE KEY UPDATE changed_at = VALUES(changed_at), device = VALUES(device), device_at = VALUES(device_at)")
    void putStamp(@org.apache.ibatis.annotations.Param("item") String item, @org.apache.ibatis.annotations.Param("changedAt") long changedAt,
                  @org.apache.ibatis.annotations.Param("device") String device, @org.apache.ibatis.annotations.Param("deviceAt") long deviceAt);
}
