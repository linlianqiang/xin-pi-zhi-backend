package com.xinpizhi.community.learning;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.mock.web.MockMultipartFile;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.xinpizhi.community.learning.Documents.obj;
@SpringBootTest
@Transactional
class CommunityImagesTest {
 @Autowired Documents db;
 @TempDir Path dir;
 @Test void uploadAndReference() throws Exception {
  var images=new CommunityImages(db,dir.toString());
  var bytes=new java.io.ByteArrayOutputStream();
  javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,3,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",bytes);
  var image=images.upload("author",new MockMultipartFile("file","test.png","image/png",bytes.toByteArray()));
  assertEquals(2,image.get("width"));
  assertTrue(images.read(image.get("id").toString()).getBody().length>0);
  var service=new CommunityService(db,images);
  var post=(Map<?,?>)service.create("author",obj("imageIds",List.of(image.get("id"))));
  assertEquals(1,((List<?>)post.get("images")).size());
  var comment=(Map<?,?>)service.comment(post.get("id").toString(),"author",obj("imageIds",List.of(image.get("id"))));
  var reply=(Map<?,?>)service.comment(post.get("id").toString(),"author",obj("parentCommentId",comment.get("id"),"imageIds",List.of(image.get("id"))));
  assertEquals(false,reply.get("canReply"));
  assertThrows(ApiError.class,()->images.resolve("other",List.of(image.get("id")),3));
  assertThrows(ApiError.class,()->images.resolve("author",List.of(image.get("id"),image.get("id")),3));
  assertThrows(ApiError.class,()->images.upload("author",new MockMultipartFile("file","fake.png","image/png","invalid".getBytes())));
 }
}
