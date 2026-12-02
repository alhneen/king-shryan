const crypto = require("node:crypto");

module.exports = async function handler(req, res) {
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "GET") return res.status(405).json({ok:false,error:"METHOD_NOT_ALLOWED"});
  if (String(req.query.pin || "") !== String(process.env.DISTRIBUTION_PIN || "")) {
    return res.status(401).json({ok:false,error:"INVALID_PIN"});
  }
  const keyId=process.env.B2_KEY_ID, secret=process.env.B2_APP_KEY;
  const bucket=process.env.B2_BUCKET || "king-shryan-music";
  const region=process.env.B2_REGION || "us-east-005";
  if(!keyId || !secret) return res.status(503).json({ok:false,error:"B2_CREDENTIALS_MISSING"});
  const host="s3."+region+".backblazeb2.com";
  const path="/"+encodeURIComponent(bucket);
  try {
    const existing=await signedRequest({method:"GET",host,path,region,keyId,secret,body:""});
    let rules="";
    if(existing.ok) {
      const xml=await existing.text();
      rules=(xml.match(/<CORSRule>[\\s\\S]*?<\\/CORSRule>/g)||[]).join("");
    }
    if(!rules.includes("<AllowedOrigin>https://king-shryan.vercel.app</AllowedOrigin>")) {
      rules += "<CORSRule><ID>KINGSHRYANUPLOAD</ID><AllowedOrigin>https://king-shryan.vercel.app</AllowedOrigin><AllowedMethod>PUT</AllowedMethod><AllowedMethod>GET</AllowedMethod><AllowedMethod>HEAD</AllowedMethod><AllowedHeader>*</AllowedHeader><ExposeHeader>ETag</ExposeHeader><MaxAgeSeconds>3600</MaxAgeSeconds></CORSRule>";
    }
    const xml="<CORSConfiguration>"+rules+"</CORSConfiguration>";
    const saved=await signedRequest({method:"PUT",host,path,region,keyId,secret,body:xml,contentType:"application/xml"});
    if(!saved.ok) {
      const detail=(await saved.text()).slice(0,500);
      console.error("B2 CORS setup failed",saved.status,detail);
      return res.status(502).json({ok:false,error:"B2_CORS_UPDATE_FAILED",status:saved.status,detail});
    }
    return res.status(200).json({ok:true,message:"CORS upload access enabled for KING SHRYAN."});
  } catch(e) {
    console.error("B2 CORS setup error",e);
    return res.status(500).json({ok:false,error:"B2_CORS_SETUP_ERROR"});
  }
};

function enc(v){return encodeURIComponent(String(v)).replace(/[!'()*]/g,c=>"%"+c.charCodeAt(0).toString(16).toUpperCase());}
function hash(v){return crypto.createHash("sha256").update(v).digest("hex");}
function hmac(k,v){return crypto.createHmac("sha256",k).update(v).digest();}
function signingKey(s,d,r){return hmac(hmac(hmac(hmac("AWS4"+s,d),r),"s3"),"aws4_request");}
async function signedRequest(o){
  const body=o.body||"";
  const now=new Date();
  const amz=now.toISOString().replace(/[:-]|\\.\\d{3}/g,"");
  const date=amz.slice(0,8);
  const payload=hash(body);
  const headers={"host":o.host,"x-amz-content-sha256":payload,"x-amz-date":amz};
  if(o.contentType) headers["content-type"]=o.contentType;
  const names=Object.keys(headers).sort();
  const canonicalHeaders=names.map(k=>k+":"+headers[k]+"\\n").join("");
  const signed=names.join(";");
  const query="cors=";
  const canonical=o.method+"\\n"+o.path+"\\n"+query+"\\n"+canonicalHeaders+"\\n"+signed+"\\n"+payload;
  const scope=date+"/"+o.region+"/s3/aws4_request";
  const stringToSign="AWS4-HMAC-SHA256\\n"+amz+"\\n"+scope+"\\n"+hash(canonical);
  const sig=crypto.createHmac("sha256",signingKey(o.secret,date,o.region)).update(stringToSign).digest("hex");
  const auth="AWS4-HMAC-SHA256 Credential="+o.keyId+"/"+scope+", SignedHeaders="+signed+", Signature="+sig;
  return fetch("https://"+o.host+o.path+"?cors",{method:o.method,headers:{...headers,Authorization:auth},body:o.method==="PUT"?body:undefined});
}
