module.exports = async function handler(req, res) {
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "GET") return res.status(405).json({ok:false,error:"METHOD_NOT_ALLOWED"});
  if (String(req.query.pin || "") !== String(process.env.DISTRIBUTION_PIN || "")) return res.status(401).json({ok:false,error:"INVALID_PIN"});
  try {
    const keyId=process.env.B2_KEY_ID, appKey=process.env.B2_APP_KEY;
    const bucketName=process.env.B2_BUCKET || "king-shryan-music";
    if(!keyId || !appKey) return res.status(503).json({ok:false,error:"B2_CREDENTIALS_MISSING"});
    const auth=await fetch("https://api.backblazeb2.com/b2api/v4/b2_authorize_account",{
      headers:{Authorization:"Basic "+Buffer.from(keyId+":"+appKey).toString("base64")}
    });
    const authData=await auth.json();
    if(!auth.ok) return res.status(502).json({ok:false,error:"B2_AUTH_FAILED",detail:authData});
    const base=authData.apiInfo.storageApi.apiUrl+"/b2api/v4/";
    const list=await fetch(base+"b2_list_buckets",{
      method:"POST",
      headers:{Authorization:authData.authorizationToken,"Content-Type":"application/json"},
      body:JSON.stringify({accountId:authData.accountId,bucketName})
    });
    const listData=await list.json();
    if(!list.ok || !listData.buckets || !listData.buckets.length) return res.status(502).json({ok:false,error:"B2_BUCKET_LOOKUP_FAILED",detail:listData});
    const bucket=listData.buckets[0];
    const rules=Array.isArray(bucket.corsRules)?bucket.corsRules.slice():[];
    const ruleName="kingShryanWebUpload";
    const existing=rules.findIndex(r=>r.corsRuleName===ruleName);
    const uploadRule={
      corsRuleName:ruleName,
      allowedOrigins:["https://king-shryan.vercel.app"],
      allowedOperations:["s3_put","s3_get","s3_head"],
      allowedHeaders:["*"],
      exposeHeaders:["ETag"],
      maxAgeSeconds:3600
    };
    if(existing>=0) rules[existing]=uploadRule; else rules.push(uploadRule);
    const update=await fetch(base+"b2_update_bucket",{
      method:"POST",
      headers:{Authorization:authData.authorizationToken,"Content-Type":"application/json"},
      body:JSON.stringify({accountId:authData.accountId,bucketId:bucket.bucketId,corsRules:rules})
    });
    const updateData=await update.json();
    if(!update.ok) return res.status(502).json({ok:false,error:"B2_CORS_UPDATE_FAILED",detail:updateData});
    return res.status(200).json({ok:true,bucket:bucketName,bucketAccess:bucket.bucketType,corsRule:uploadRule.corsRuleName,message:"CORS enabled for KING SHRYAN uploads."});
  } catch(error) {
    console.error("B2 Native CORS setup failed",error);
    return res.status(500).json({ok:false,error:"B2_CORS_SETUP_ERROR",detail:String(error && error.message || error)});
  }
};
