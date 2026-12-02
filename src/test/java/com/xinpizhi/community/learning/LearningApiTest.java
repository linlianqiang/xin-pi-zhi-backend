package com.xinpizhi.community.learning;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import static com.xinpizhi.community.learning.Documents.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest @AutoConfigureMockMvc
class LearningApiTest {
 @Autowired MockMvc mvc;@Autowired Documents db;@Autowired JdbcTemplate jdbc;@Autowired ObjectMapper json;
 @MockitoBean WechatClient wechat;
 String token;
 @BeforeEach void setup()throws Exception{jdbc.update("DELETE FROM app_document");when(wechat.appid()).thenReturn("test");when(wechat.exchange(anyString())).thenAnswer(i->obj("openid",i.getArgument(0)));
 db.save("category","1",obj("id","1","name","消防","availability","AVAILABLE"));db.save("subject","1:2",obj("id","1:2","categoryId","1","subjectId","2","name","实务","availability","AVAILABLE"));db.save("chapter","3",obj("id","3","categoryId","1","subjectId","2","parentId",null,"name","燃烧","availability","AVAILABLE"));
 db.save("question","practice:4",obj("id","practice:4","categoryId","1","subjectId","2","chapterIds",List.of("3"),"type","SINGLE","titleHtml","测试题","options",List.of(obj("key","A","textHtml","甲"),obj("key","B","textHtml","乙")),"correctOptions",List.of("B"),"analysisHtml","解析","availability","AVAILABLE","score",1));
 db.save("paper","5",obj("id","5","categoryId","1","subjectId","2","kind","PAST_PAPER","questionIds",List.of("practice:4"),"durationSeconds",3600,"availability","AVAILABLE")); token=login("user").get("accessToken").toString();}
 Map<String,Object> login(String code)throws Exception{return data(mvc.perform(post("/api/v1/auth/wechat/login").contentType("application/json").content(json.writeValueAsString(obj("code",code,"consent",obj("accepted",true,"termsVersion","2026-11-17","privacyVersion","2026-11-17"))))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());}
 @SuppressWarnings("unchecked") Map<String,Object> data(String s)throws Exception{return (Map<String,Object>)json.readValue(s,Map.class).get("data");}
 String create(String mode)throws Exception{var b=obj("categoryId","1","subjectId","2","mode",mode);b.put(mode.equals("CHAPTER")?"chapterId":"paperId",mode.equals("CHAPTER")?"3":"5");return data(mvc.perform(post("/api/v1/study/practice-sessions").header("Authorization","Bearer "+token).header("Idempotency-Key",UUID.randomUUID().toString()).contentType("application/json").content(json.writeValueAsString(b))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").toString();}
 @Test void guestAndInvalidToken()throws Exception{mvc.perform(get("/api/v1/study/categories")).andExpect(status().isOk());mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());mvc.perform(get("/api/v1/study/categories").header("Authorization","Bearer invalid")).andExpect(status().isUnauthorized());}
 @Test void practiceAndIsolation()throws Exception{String id=create("CHAPTER"),base="/api/v1/study/practice-sessions/"+id;
 mvc.perform(get(base+"/questions").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].correctOptions").doesNotExist()).andExpect(jsonPath("$.data.items[0].analysisHtml").doesNotExist());
 String body="{\"selectedOptions\":[\"A\"],\"revision\":0,\"elapsedSeconds\":0}";
 for(int i=0;i<2;i++)mvc.perform(put(base+"/answers/practice:4").header("Authorization","Bearer "+token).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.data.verdict").value("WRONG"));assertEquals(1,db.all("attempt").size());
 mvc.perform(get("/api/v1/study/wrong-questions?categoryId=1&subjectId=2").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.total").value(1));
 String other=login("other").get("accessToken").toString();mvc.perform(get(base).header("Authorization","Bearer "+other)).andExpect(status().isNotFound());}
 @Test void examHidesAnswersUntilFinish()throws Exception{String base="/api/v1/study/practice-sessions/"+create("PAST_PAPER");mvc.perform(put(base+"/answers/practice:4").header("Authorization","Bearer "+token).contentType("application/json").content("{\"selectedOptions\":[\"B\"],\"revision\":0}")).andExpect(jsonPath("$.data.saved").value(true)).andExpect(jsonPath("$.data.verdict").doesNotExist());mvc.perform(get(base+"/results/practice:4").header("Authorization","Bearer "+token)).andExpect(status().isConflict());mvc.perform(post(base+"/finish").header("Authorization","Bearer "+token).header("Idempotency-Key",UUID.randomUUID().toString())).andExpect(status().isOk()).andExpect(jsonPath("$.data.score").value(1.0));mvc.perform(get(base+"/results/practice:4").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.verdict").value("CORRECT"));}
 @Test void refreshReplayRevokesFamily()throws Exception{var t=login("refresh-user");String body=json.writeValueAsString(obj("refreshToken",t.get("refreshToken")));var next=data(mvc.perform(post("/api/v1/auth/refresh").contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());mvc.perform(post("/api/v1/auth/refresh").contentType("application/json").content(body)).andExpect(status().isUnauthorized());mvc.perform(get("/api/v1/users/me").header("Authorization","Bearer "+next.get("accessToken"))).andExpect(status().isUnauthorized());}
 @Test void notesOptimisticLockAndFavorite()throws Exception{String base="/api/v1/study/notes/practice:4";for(int i=0;i<2;i++)mvc.perform(put(base).header("Authorization","Bearer "+token).contentType("application/json").content("{\"content\":\"记住\",\"version\":0}")).andExpect(i==0?status().isOk():status().isConflict());mvc.perform(put("/api/v1/study/favorites/practice:4").header("Authorization","Bearer "+token)).andExpect(status().isOk());mvc.perform(get("/api/v1/study/favorites?categoryId=1&subjectId=2").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.total").value(1));}

 @Test void encodedQuestionIdFavorite()throws Exception{
  var uri=java.net.URI.create("/api/v1/study/favorites/practice%3A4");
  mvc.perform(put(uri).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.questionId").value("practice:4")).andExpect(jsonPath("$.data.favorite").value(true));
  mvc.perform(get("/api/v1/study/favorites?categoryId=1&subjectId=2").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.total").value(1));
  mvc.perform(delete(uri).header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.favorite").value(false));
 }

 @Test void favoriteDirectoryAndScopedPractice()throws Exception{
  mvc.perform(get("/api/v1/study/favorites/chapters?categoryId=1&subjectId=2")).andExpect(status().isUnauthorized());
  mvc.perform(put("/api/v1/study/favorites/practice:4").header("Authorization","Bearer "+token)).andExpect(status().isOk());
  mvc.perform(get("/api/v1/study/favorites/chapters?categoryId=1&subjectId=2").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].favoriteCount").value(1));
  mvc.perform(post("/api/v1/study/practice-sessions").header("Authorization","Bearer "+token).header("Idempotency-Key",UUID.randomUUID().toString()).contentType("application/json").content("{\"categoryId\":\"1\",\"subjectId\":\"2\",\"mode\":\"FAVORITE\",\"chapterId\":\"3\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
 }

 @Test void wrongDirectoryAndScopedPractice()throws Exception{
  mvc.perform(get("/api/v1/study/wrong-questions/chapters?categoryId=1&subjectId=2")).andExpect(status().isUnauthorized());
  for(int i=0;i<2;i++){
   String base="/api/v1/study/practice-sessions/"+create("CHAPTER");
   mvc.perform(put(base+"/answers/practice:4").header("Authorization","Bearer "+token).contentType("application/json").content("{\"selectedOptions\":[\"A\"],\"revision\":0}")).andExpect(status().isOk());
  }
  mvc.perform(get("/api/v1/study/wrong-questions/chapters?categoryId=1&subjectId=2").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].wrongCount").value(1));
  mvc.perform(post("/api/v1/study/practice-sessions").header("Authorization","Bearer "+token).header("Idempotency-Key",UUID.randomUUID().toString()).contentType("application/json").content("{\"categoryId\":\"1\",\"subjectId\":\"2\",\"mode\":\"WRONG\",\"chapterId\":\"3\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
 }

 @Test void answerCardPersistsAndIsPrivate()throws Exception{
  String base="/api/v1/study/practice-sessions/"+create("CHAPTER");
  mvc.perform(get(base+"/answer-card").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].status").value("UNANSWERED"));
  mvc.perform(put(base+"/answers/practice:4").header("Authorization","Bearer "+token).contentType("application/json").content("{\"selectedOptions\":[\"B\"],\"revision\":0}")).andExpect(status().isOk());
  mvc.perform(get(base+"/answer-card").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.items[0].status").value("CORRECT")).andExpect(jsonPath("$.data.counts.CORRECT").value(1));
  String other=login("card-other").get("accessToken").toString();
  mvc.perform(get(base+"/answer-card").header("Authorization","Bearer "+other)).andExpect(status().isNotFound());
  String examBase="/api/v1/study/practice-sessions/"+create("PAST_PAPER");
  mvc.perform(put(examBase+"/answers/practice:4").header("Authorization","Bearer "+token).contentType("application/json").content("{\"selectedOptions\":[\"A\"],\"revision\":0}")).andExpect(status().isOk());
  mvc.perform(get(examBase+"/answer-card").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.items[0].status").value("ANSWERED"));
 }

 @Test void catalogAndPersonalRoutes()throws Exception{
  for(String path:List.of("/study/categories/1/subjects","/study/home?categoryId=1&subjectId=2","/study/chapters?categoryId=1&subjectId=2","/study/knowledge/nodes?categoryId=1&subjectId=2","/study/knowledge/nodes/3","/study/daily-question?categoryId=1&subjectId=2","/study/papers?categoryId=1&subjectId=2&kind=PAST_PAPER","/study/papers/5","/study/statistics?categoryId=1&subjectId=2","/study/practice-sessions","/study/notes?categoryId=1&subjectId=2","/users/me"))mvc.perform(get("/api/v1"+path).header("Authorization","Bearer "+token)).andExpect(status().isOk());
  mvc.perform(put("/api/v1/users/me/study-preference").header("Authorization","Bearer "+token).contentType("application/json").content("{\"categoryId\":\"1\",\"subjectId\":\"2\"}")).andExpect(status().isOk());
  mvc.perform(put("/api/v1/study/knowledge/nodes/3/progress").header("Authorization","Bearer "+token).contentType("application/json").content("{\"completed\":true}")).andExpect(status().isOk());
  mvc.perform(get("/api/v1/study/favorites?categoryId=1&subjectId=2&pageSize=101").header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
  mvc.perform(post("/api/v1/auth/logout").header("Authorization","Bearer "+token)).andExpect(status().isOk());mvc.perform(get("/api/v1/users/me").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
 }
 @Test void idempotencyAndDailyCompletion()throws Exception{
  String key=UUID.randomUUID().toString(),body="{\"categoryId\":\"1\",\"subjectId\":\"2\",\"mode\":\"DAILY\"}";
  String id=null;
  for(int i=0;i<2;i++){var r=data(mvc.perform(post("/api/v1/study/practice-sessions").header("Authorization","Bearer "+token).header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());if(id!=null)assertEquals(id,r.get("id"));id=r.get("id").toString();}
  mvc.perform(put("/api/v1/study/practice-sessions/"+id+"/answers/practice:4").header("Authorization","Bearer "+token).contentType("application/json").content("{\"selectedOptions\":[\"B\"],\"revision\":0}")).andExpect(status().isOk());
  mvc.perform(get("/api/v1/study/daily-question?categoryId=1&subjectId=2").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.answered").value(true)).andExpect(jsonPath("$.data.streakDays").value(1));
 }
 @Test void expiredExamSettlesAndInvalidConsentRejected()throws Exception{
  String id=create("PAST_PAPER");var s=db.read("session",id);s.put("expiresAt",java.time.Instant.now().minusSeconds(1).toString());db.save("session",id,s);
  mvc.perform(get("/api/v1/study/practice-sessions/"+id).header("Authorization","Bearer "+token)).andExpect(jsonPath("$.data.status").value("FINISHED"));
  mvc.perform(post("/api/v1/auth/wechat/login").contentType("application/json").content("{\"code\":\"bad\",\"consent\":{\"accepted\":false}}")).andExpect(status().isBadRequest());
 }
}
