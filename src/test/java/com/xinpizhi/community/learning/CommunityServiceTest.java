package com.xinpizhi.community.learning;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static com.xinpizhi.community.learning.Documents.obj;

@SpringBootTest
@Transactional
class CommunityServiceTest {
    @Autowired CommunityService service;
    @Test void lifecycleAndOwnership() {
        var created=(Map<?,?>)service.create("author",obj("content","今天完成一章"));
        assertEquals("今天完成一章",created.get("content"));
        assertFalse(created.containsKey("title"));
        String id=created.get("id").toString();
        service.like(id,"reader",true);
        assertEquals(1,((Map<?,?>)service.like(id,"reader",true)).get("likeCount"));
        service.comment(id,"reader",obj("content","一起加油"));
        assertEquals(1,((Map<?,?>)service.detail(id,"reader")).get("commentCount"));
        assertEquals(403,assertThrows(ApiError.class,()->service.delete(id,"reader")).status);
        assertEquals(0,((Map<?,?>)service.like(id,"reader",false)).get("likeCount"));
        service.delete(id,"author");
        assertThrows(ApiError.class,()->service.detail(id,"author"));
    }
    @Test void repliesAreLimitedToOneLevelAndSamePost() {
        String id=((Map<?,?>)service.create("author",obj("content","test"))).get("id").toString();
        String other=((Map<?,?>)service.create("author",obj("content","test"))).get("id").toString();
        var root=(Map<?,?>)service.comment(id,"reader",obj("content","主评论"));
        assertNull(root.get("parentCommentId"));
        assertEquals(true,root.get("canReply"));
        var reply=(Map<?,?>)service.comment(id,"another",obj("content","回复","parentCommentId",root.get("id")));
        assertEquals(root.get("id"),reply.get("parentCommentId"));
        assertEquals(false,reply.get("canReply"));
        assertEquals("COMMENT_REPLY_DEPTH_EXCEEDED",assertThrows(ApiError.class,()->service.comment(id,"reader",obj("content","三级","parentCommentId",reply.get("id")))).code);
        assertEquals(404,assertThrows(ApiError.class,()->service.comment(other,"reader",obj("content","跨动态","parentCommentId",root.get("id")))).status);
        assertEquals(404,assertThrows(ApiError.class,()->service.comment(id,"reader",obj("content","不存在","parentCommentId","missing"))).status);
        assertEquals(400,assertThrows(ApiError.class,()->service.comment(id,"reader",obj("content","错误类型","parentCommentId",123))).status);
        assertEquals(2,((Map<?,?>)service.comments(id,1,20)).get("total"));
        assertEquals(2,((Map<?,?>)service.detail(id,"reader")).get("commentCount"));
    }
    @Test void validatesInput() {
        assertThrows(ApiError.class,()->service.create("author",obj("content"," ")));
        assertThrows(ApiError.class,()->service.list(null,0,20));
        assertThrows(ApiError.class,()->service.list(null,1,101));
    }
}
