import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const read=path=>readFileSync(path,'utf8');
test('restricted runtime retains a closed environment and never receives Redis administrator credentials',()=>{
 const expected=['PATH','JAVA_HOME','HICH_EXECUTION_MODE','DB_HOST','DB_PORT','DB_NAME','DB_RUNTIME_USER','DB_RUNTIME_PASSWORD','REDIS_HOST','REDIS_PORT','REDIS_RUNTIME_DIRECTORY','REDIS_CA_FILE','REDIS_TLS_PORT','SESSION_KEYRING_FILE'].sort();
 const launcher=read('scripts/launch-restricted-web.sh');
 const list=launcher.match(/case "\$key" in (PATH\|[^)]+)\)/)?.[1].split('|').sort();
 assert.deepEqual(list,expected);
 assert.doesNotMatch(launcher,/source\s|eval\s/);
 const compose=read('compose.yml').split('  web-runtime:')[1].split('  central-migration:')[0];
 assert.doesNotMatch(compose,/REDIS_PASSWORD|acl_ops|\/control|redis-acl|redis-tls/);
 for(const key of ['REDIS_RUNTIME_DIRECTORY','REDIS_CA_FILE','SESSION_KEYRING_FILE'])assert.ok(compose.includes(key));
 assert.ok(compose.includes('/run/redis-runtime:ro'));assert.ok(compose.includes('/run/redis-ca:ro'));
});
test('session storage has no Java serializer fallback and privileged Redis setup stays outside the application artifact',()=>{
 const session=read('Backend/src/main/java/com/saaserp/erp/config/HttpSessionConfig.java');
 assert.doesNotMatch(session,/RedisSerializer::java|JdkSerializationRedisSerializer|springSessionDefaultRedisSerializer/);
 const codec=read('Backend/src/main/java/com/saaserp/erp/platform/identity/infrastructure/session/AuthenticatedSessionCodec.java');
 assert.doesNotMatch(codec,/ObjectInputStream|Class\.forName|readObject\(|enableDefaultTyping|activateDefaultTyping/);
 const workflow=read('.github/workflows/backend-ci.yml');
 assert.ok(workflow.indexOf('Install isolated Redis ACL and TLS fixtures')<workflow.indexOf('name: Build and run tests'));
 assert.match(workflow,/rm -rf "\$RUNNER_TEMP\/hich-redis-fixture"/);
 const setup=read('.github/scripts/prepare-redis-security-fixtures.sh');
 assert.doesNotMatch(setup,/docker\s+(?:run|create|rm|restart)|FLUSHALL|FLUSHDB/);
 assert.ok(setup.includes('target/test-classes:target/classes:'));
});
test('owner-rendered production ACL has exact commands, keys and no channels',()=>{
 const lines=read('infrastructure/redis/users.acl.template').split('\n').filter(line=>line.startsWith('user '));
 const common=['+ping','+hello','+acl|whoami','+client|setinfo'];
 const expected={
  hich_auth:[...common,'+hget','+hgetall','+hset','+hdel','+hincrby','+exists','+rename','+persist','+pexpireat','+del','+evalsha'],
  hich_limiter:[...common,'+incr','+expire','+get','+del','+evalsha'],
  'hich_tenant_${TENANT_UUID}':[...common,'+get','+set','+del','+pttl','+ttl','+evalsha','+time','+zrangebyscore','+hdel','+zrem','+hget','+hvals','+hexists','+hlen','+hset','+zadd'],
  hich_monitor:[...common,'+info'],
  hich_acl_ops:[...common,'+acl|setuser','+acl|getuser','+script|load','+script|exists'],
  hich_execution:common,
 };
 assert.equal(lines.length,7);assert.ok(lines.includes('user default reset off'));
 for(const [user,commands] of Object.entries(expected)){
  const line=lines.find(line=>line.startsWith(`user ${user} `));assert.ok(line);
  const words=line.split(/\s+/);assert.deepEqual(words.filter(w=>w.startsWith('+')).sort(),[...commands].sort());
  assert.ok(words.includes('-@all'));assert.ok(words.includes('resetchannels'));assert.ok(words.includes('reset'));
  assert.equal(words.filter(w=>w.startsWith('&')).length,0);
 }
 const tenant=lines.find(line=>line.startsWith('user hich_tenant_'));
 assert.deepEqual(tenant.split(/\s+/).filter(w=>w.startsWith('~')),['~hich:tenant:${TENANT_UUID}:*']);
 for(const user of ['hich_monitor','hich_acl_ops','hich_execution'])assert.ok(lines.find(line=>line.startsWith(`user ${user} `)).includes('resetkeys'));
});

test('hosted Redis publishes the TLS endpoint used by runner-host Maven tests',()=>{
 const workflow=read('.github/workflows/backend-ci.yml');
 const redis=workflow.split('\n      redis:\n')[1]?.split('\n    env:')[0];
 assert.ok(redis,'Redis service must exist');
 const published=redis.match(/\n        ports:\n((?:          - [^\n]+\n)+)/)?.[1]
  .trim().split('\n').map(line=>line.trim().replace(/^- /,''));
 // Independent reviewed contract: setup uses 6379; authenticated TLS clients use 6380.
 assert.deepEqual(published,['6379:6379','6380:6380']);
 assert.match(workflow,/\n      REDIS_HOST: localhost\n/);
});

test('cache quota memory policy is explicit in deployment and fresh hosted fixtures',()=>{
 const deployment=read('infrastructure/redis/redis-security.conf.example');
 assert.match(deployment,/^maxmemory 256mb$/m);
 assert.match(deployment,/^maxmemory-policy noeviction$/m);
 const fixture=read('Backend/src/test/java/com/saaserp/erp/security/RedisSecurityFixtureInstaller.java');
 assert.ok(fixture.includes('redis.configSet("maxmemory", "268435456")'));
 assert.ok(fixture.includes('redis.configSet("maxmemory-policy", "noeviction")'));
 assert.ok(fixture.includes('redis.scriptLoad(com.saaserp.erp.shared.cache.infrastructure.redis.RedisTenantCache.QUOTA_SCRIPT)'));
});
