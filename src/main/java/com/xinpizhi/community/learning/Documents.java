package com.xinpizhi.community.learning;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public class Documents {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public Documents(JdbcTemplate jdbc,ObjectMapper json) { this.jdbc=jdbc; this.json=json; }
    public void lock() { jdbc.queryForObject("SELECT id FROM app_lock WHERE id=1 FOR UPDATE", Integer.class); }
    public Map<String,Object> read(String ns,String id) {
        var rows=jdbc.query("SELECT payload FROM app_document WHERE namespace=? AND doc_id=?",(rs,n)->decode(rs.getString(1)),ns,id);
        return rows.isEmpty()?null:rows.get(0);
    }
    public List<Map<String,Object>> all(String ns) {
        return jdbc.query("SELECT payload FROM app_document WHERE namespace=? ORDER BY doc_id",(rs,n)->decode(rs.getString(1)),ns);
    }
    public void save(String ns,String id,Map<String,Object> data) {
        String value=encode(data);
        if(jdbc.update("UPDATE app_document SET payload=? WHERE namespace=? AND doc_id=?",value,ns,id)==0)
            jdbc.update("INSERT INTO app_document(namespace,doc_id,payload) VALUES(?,?,?)",ns,id,value);
    }
    public void delete(String ns,String id) { jdbc.update("DELETE FROM app_document WHERE namespace=? AND doc_id=?",ns,id); }
    public String encode(Object value) { try { return json.writeValueAsString(value); } catch(Exception e) { throw new IllegalStateException(e); } }
    public Map<String,Object> decode(String value) { try { return json.readValue(value,new TypeReference<Map<String,Object>>(){}); } catch(Exception e) { throw new IllegalStateException(e); } }
    public static Map<String,Object> obj(Object... values) {
        Map<String,Object> m=new LinkedHashMap<>(); for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]); return m;
    }
    public static String str(Map<String,Object> m,String k) { return Objects.toString(m.get(k),""); }
    public static int number(Map<String,Object> m,String k,int fallback) {
        try { return m.containsKey(k)?Integer.parseInt(m.get(k).toString()):fallback; } catch(Exception e){throw ApiError.bad(k+" 必须为整数");}
    }
    public static String required(Map<String,Object> m,String k) {String s=str(m,k).trim();if(s.isEmpty()||s.length()>512)throw ApiError.bad(k+" 必填且不能超长");return s;}
}
