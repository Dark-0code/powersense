package com.powersense.mobile;

import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class CloudClient {
    private CloudClient(){}
    static String base(String input)throws MalformedURLException {
        URL u=new URL(input.trim());
        if(!"https".equals(u.getProtocol())||u.getHost().isEmpty()||u.getUserInfo()!=null||u.getQuery()!=null||u.getRef()!=null)throw new MalformedURLException("Use a valid HTTPS power analytics endpoint.");
        return input.trim().replaceAll("/+$","");
    }
    static JSONObject analyze(String endpoint,JSONObject payload)throws Exception{
        URL url=new URL(base(endpoint)+"/api/v1/insights");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(25000);c.setReadTimeout(40000);
        c.setRequestMethod("POST");c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");c.setDoOutput(true);
        byte[] body=payload.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(body.length);
        try{
            try(OutputStream out=c.getOutputStream()){out.write(body);}
            int status=c.getResponseCode();
            InputStream in=status>=200&&status<300?c.getInputStream():c.getErrorStream();
            if(in==null)throw new IOException("Cloud response "+status);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream bodyStream=in){byte[] buffer=new byte[4096];int len;while((len=bodyStream.read(buffer))!=-1){bytes.write(buffer,0,len);if(bytes.size()>262144)throw new IOException("Cloud response too large");}}
            JSONObject r=new JSONObject(bytes.toString("UTF-8"));
            if(status<200||status>=300)throw new IOException("Cloud "+status+": "+r.optString("error","Request failed"));
            return r;
        }finally{c.disconnect();}
    }
}
