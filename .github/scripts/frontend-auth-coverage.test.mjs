import test from 'node:test';
import assert from 'node:assert/strict';
import * as protection from '../../Frontend/src/security/accountProtection.js';
// Reset through the real public logout contract; keep one module identity in LCOV.
async function fresh() {
 const previous=globalThis.fetch;
 globalThis.fetch=async()=>response(200,{token:'synthetic-csrf'});
 try { await protection.logout(); } finally { globalThis.fetch=previous; }
 return protection;
}
const response=(status,body={})=>({status,ok:status>=200&&status<300,json:async()=>body});
test('factor and account mutations bind CSRF and never retry rejected credentials',async()=>{
 const calls=[];globalThis.fetch=async(url,options)=>{calls.push({url,options});return response(200,url.endsWith('/csrf')?{token:'synthetic-csrf'}:{ok:true});};
 const api=await fresh();
 for(const [method,args]of [['beginMfa',['user@example.test','synthetic-password']],['enrollTotp',[]],['confirmTotp',['123456']],['verifyTotp',['123456']],['recoveryCodes',[]],['recoverFactors',['synthetic-code']],['listFactors',[]],['removeFactor',['credential-id']],['changePassword',['old','new']],['revokeAllSessions',[]],['requestEmailVerification',['user@example.test']],['requestPasswordReset',['user@example.test']],['requestEnrollment',['user@example.test']],['cancelMfa',[]]])await api[method](...args);
 assert.equal(calls.filter(c=>c.url.endsWith('/csrf')).length,1);
 for(const c of calls){assert.equal(c.options.credentials,'same-origin');assert.equal(c.options.cache,'no-store');if(c.options.method==='POST')assert.equal(c.options.headers['X-CSRF-TOKEN'],'synthetic-csrf');}
 assert.equal(calls[1].options.body.get('email'),'user@example.test');
 for(const status of [401,403,503,429,500]){let posts=0;globalThis.fetch=async url=>url.endsWith('/csrf')?response(200,{token:'synthetic-csrf'}):(posts++,response(status));await assert.rejects(api.verifyTotp('123456'),status===429?/Try again later/:/rejected/);assert.equal(posts,1);}
});
test('CSRF refreshes once after revocation and rotates after authentication changes',async()=>{
 let acquisitions=0;globalThis.fetch=async url=>url.endsWith('/csrf')?response(++acquisitions===1?401:200,{token:'synthetic-csrf'}):response(204);
 const api=await fresh();for(const method of ['finishMfa','logout','verifyEmail','resetPassword','approveEnrollment'])await api[method]('synthetic-code');assert.equal(acquisitions,6);
 globalThis.fetch=async()=>response(503);await assert.rejects(api.listFactors(),/unavailable/);
 globalThis.fetch=async url=>response(url.endsWith('/csrf')?200:202,{token:'synthetic-csrf'});assert.equal(await api.cancelMfa(),undefined);
});
test('WebAuthn rejects unsupported contexts and binds credential completion to the server challenge',async()=>{
 const api=await fresh();globalThis.window={isSecureContext:false};Object.defineProperty(globalThis,'navigator',{value:{},configurable:true});await assert.rejects(api.webAuthnFactor(),/secure browser/);
 window.isSecureContext=true;window.PublicKeyCredential=true;navigator.credentials={};globalThis.PublicKeyCredential={};await assert.rejects(api.webAuthnFactor(),/JSON API/);
 const calls=[];globalThis.fetch=async(url,options)=>{calls.push({url,options});return response(200,url.endsWith('/csrf')?{token:'synthetic-csrf'}:{challengeId:'server-challenge',publicKey:{challenge:'encoded'}});};
 for(const registration of [false,true]){PublicKeyCredential[registration?'parseCreationOptionsFromJSON':'parseRequestOptionsFromJSON']=v=>({parsed:v});navigator.credentials[registration?'create':'get']=async({publicKey})=>{assert.deepEqual(publicKey,{parsed:{challenge:'encoded'}});return{toJSON:()=>({id:'credential-id'})};};await api.webAuthnFactor(registration);const body=JSON.parse(calls.at(-1).options.body);assert.equal(body.challengeId,'server-challenge');assert.deepEqual(JSON.parse(body.credential),{id:'credential-id'});}
 navigator.credentials.get=async()=>null;await assert.rejects(api.webAuthnFactor(),/did not complete/);navigator.credentials.get=async()=>({});await assert.rejects(api.webAuthnFactor(),/did not complete/);
});
