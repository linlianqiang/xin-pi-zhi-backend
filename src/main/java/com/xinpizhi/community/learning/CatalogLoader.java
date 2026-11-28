package com.xinpizhi.community.learning;

import org.springframework.stereotype.Component;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import java.nio.file.*;
import java.util.*;
import static com.xinpizhi.community.learning.Documents.*;

@Component
public class CatalogLoader implements ApplicationRunner {
    private final Documents db;private final ObjectMapper json;private final String file;
    public CatalogLoader(Documents db,ObjectMapper json,@Value("${app.catalog-file}") String file){this.db=db;this.json=json;this.file=file;}
    @Override @Transactional
    @SuppressWarnings("unchecked")
    public void run(ApplicationArguments args)throws Exception {
        if(file.isBlank())return;
        var root=json.readTree(Files.readString(Path.of(file)));db.lock();
        for(String ns:List.of("category","subject","chapter","question","paper")) {
            if(!root.path(ns).isArray())throw new IllegalArgumentException("Catalog requires array: "+ns);
            Set<String> ids=new HashSet<>();
            for(var node:root.path(ns)) {
                Map<String,Object> item=json.convertValue(node,Map.class);String id=required(item,"id");
                if(!ids.add(id))throw new IllegalArgumentException("Duplicate catalog id");
                for(String field:List.of("titleHtml","materialHtml","analysisHtml","contentHtml"))if(item.containsKey(field))item.put(field,clean(str(item,field)));
                if(item.get("options") instanceof List<?> options)for(Object option:options){Map<String,Object> o=(Map<String,Object>)option;o.put("textHtml",clean(str(o,"textHtml")));}
                db.save(ns,id,item);
            }
            // Missing entries become unavailable, preserving old session snapshots.
            for(var old:db.all(ns))if(!ids.contains(str(old,"id"))){old.put("availability","PREPARING");db.save(ns,str(old,"id"),old);}
        }
    }
    public static String clean(String html){return Jsoup.clean(html,Safelist.basicWithImages().addProtocols("img","src","https").removeProtocols("img","src","http"));}
}
