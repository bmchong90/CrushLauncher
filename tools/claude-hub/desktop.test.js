'use strict';
const assert = require('node:assert/strict');
const { DatabaseSync } = require('node:sqlite');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const { desktopFeed, desktopReader } = require('./desktop');
const home = fs.mkdtempSync(path.join(os.tmpdir(), 'crush-desktop-'));
const now = Date.now();
const iso = ms => new Date(now + ms).toISOString();
const line = (type, ms) => JSON.stringify({timestamp: iso(ms), ordinal: 5, type: 'event_msg',
  payload: {type, message: 'private data', last_agent_message: 'private data'}}) + '\n';
(async () => {
try {
  const dir = path.join(home, '.codex'), t3 = path.join(home, '.t3', 'userdata');
  fs.mkdirSync(path.join(dir,'sessions'), {recursive:true});
  fs.mkdirSync(t3,{recursive:true});
  const file = path.join(dir,'sessions','test.jsonl');
  fs.writeFileSync(file,line('task_started',-4000) + line('user_message',-100));
  const db = new DatabaseSync(path.join(dir,'state_5.sqlite'));
  db.exec('CREATE TABLE threads(id, cwd, rollout_path, updated_at, archived, source, originator)');
  const add = db.prepare('INSERT INTO threads VALUES(?,?,?,?,0,?,?)');
  for (const [origin, source] of [['Codex Desktop','vscode'],['Codex Desktop','subagent']])
    add.run(origin+source, '/private data/Project', file, Math.floor(now/1000), source, origin);
  const read = desktopFeed(home);
  const poll = ms => read({serverTime:now+ms,sessions:[],allDone:true});
  assert.deepEqual(poll(0).sessions.map(s=>[s.source,s.state,s.title]),[['codex','working','Project']]);
  assert.equal(poll(0).allDone,false);
  const t = new DatabaseSync(path.join(t3,'statev2.sqlite'));
  t.exec("CREATE TABLE orchestration_v2_projection_runtime_requests(thread_id,kind,resolved_at,status,created_at);"+
    "CREATE TABLE orchestration_v2_projection_threads(thread_id,payload_json,archived_at,deleted_at);"+
    "CREATE TABLE orchestration_v2_projection_runs(thread_id,run_id,status,requested_at,completed_at,ordinal,provider);"+
    "CREATE TABLE orchestration_v2_projection_provider_threads(thread_id,provider,payload_json,updated_at);"+
    "INSERT INTO orchestration_v2_projection_provider_threads VALUES('a','codex','{\"nativeThreadRef\":{\"nativeId\":\"native\"}}',1);"+
    "CREATE TABLE orchestration_v2_projection_turn_items(turn_item_id,thread_id,run_id,updated_at,ordinal,type);"+
    "CREATE TABLE projection_projects(project_id,workspace_root);"+
    "INSERT INTO projection_projects VALUES('p','/private data/Example');"+
    "INSERT INTO orchestration_v2_projection_threads VALUES('a','{\"projectId\":\"p\"}',NULL,NULL);");
  const via = path.join(dir, 'sessions', 'via.jsonl');
  const big = JSON.stringify({type:'response_item',payload:{message:'x'.repeat(9*1024*1024)}})+'\n';
  fs.writeFileSync(via, line('task_started',-1500) + big + line('token_count',0));
  add.run('native','/private data/Example',via,Math.floor(now/1000),'vscode','T3 Code');
  db.close();
  const fallback = poll(1000).sessions;
  assert.equal(fallback.length,2);
  assert.equal(fallback[1].source,'t3');
  assert.equal(fallback[1].activity,'Codex');
  assert.equal(fallback[1].elapsedMs,2500);
  t.prepare("INSERT INTO orchestration_v2_projection_runs VALUES('a','r','running',?,NULL,1,'codex')").run(iso(0));
  t.prepare("INSERT INTO orchestration_v2_projection_turn_items VALUES('i','a','r',?,1,'file_change')").run(iso(100));
  assert.equal(poll(2000).sessions[1].activity,'Codex · Editing files');
  assert.equal(poll(2000).sessions[1].id,fallback[1].id);
  assert.deepEqual(poll(2000).sessions.map(x=>x.state),['working','working']);
  t.prepare("INSERT INTO orchestration_v2_projection_runtime_requests VALUES('a','user_input',NULL,'pending',?)").run(iso(2000));
  t.exec("ALTER TABLE orchestration_v2_projection_runtime_requests ADD COLUMN runtime_request_id;"+
    "UPDATE orchestration_v2_projection_runtime_requests SET runtime_request_id='req';"+
    "ALTER TABLE orchestration_v2_projection_turn_items ADD COLUMN payload_json;");
  t.prepare("INSERT INTO orchestration_v2_projection_turn_items VALUES('q','a','r',?,2,'user_input_request',?)")
    .run(iso(2000), JSON.stringify({requestId:'req',questions:[{question:'Which view?',options:[{label:'Compact',description:'private data'}]}]}));
  const end = line('task_complete',3000);
  fs.appendFileSync(file, end.slice(0,-1));
  fs.appendFileSync(via,line('token_count',2500));
  const waiting = poll(3000);
  assert.deepEqual(waiting.sessions.map(x=>x.state),['working','needs_input']);
  assert.deepEqual(waiting.sessions[1].decision.options, ['Compact']);
  assert.equal(waiting.sessions[1].decision.question, 'Which view?');
  t.prepare("UPDATE orchestration_v2_projection_runtime_requests SET status='resolved',resolved_at=?").run(iso(3100));
  const resolved = poll(4000).sessions[1];
  assert.equal(resolved.state,'working');
  assert(!resolved.decision);
  assert(!JSON.stringify(waiting).includes('private data'));
  fs.appendFileSync(file,'\n');
  fs.appendFileSync(via,line('task_complete',4000));
  t.prepare("UPDATE orchestration_v2_projection_runs SET completed_at=?, status='completed'").run(iso(4000));
  assert.equal(poll(5000).allDone,true);
  assert.deepEqual(poll(5000).sessions.map(x=>x.state),['done','done']);
  assert.equal(poll(17000).sessions.length,0);
  t.exec("ALTER TABLE orchestration_v2_projection_turn_items ADD COLUMN status;"+
    "UPDATE orchestration_v2_projection_turn_items SET status='waiting' WHERE turn_item_id='q';"+
    "UPDATE orchestration_v2_projection_runtime_requests SET status='pending',resolved_at=NULL");
  assert.equal(poll(18000).sessions[0].state,'needs_input');
  t.exec("UPDATE orchestration_v2_projection_turn_items SET status='completed' WHERE turn_item_id='q'");
  fs.appendFileSync(file,line('task_started',18000));
  assert.equal(poll(19000).sessions.length,1);
  const reader = desktopReader(home);
  const snapshot = {serverTime:now+18500,sessions:[],allDone:true};
  const [first, second] = await Promise.all([reader(snapshot), reader(snapshot)]);
  assert.equal(first.sessions[0].source, 'codex');
  assert.deepEqual(first, second);
  function item(payload) {
    fs.appendFileSync(file, JSON.stringify({timestamp:iso(19000),ordinal:1,type:'response_item',payload})+'\n');
  }
  const question = {type:'function_call',encrypted_content:'x'.repeat(520),name:'request_user_input_async',
    arguments:JSON.stringify({questions:[{title:'Choose a layout?',options:['List','Grid','Other']}]}),call_id:'call_test'};
  item(question);
  item({type:'function_call_output',call_id:'call_test',output:'{"accepted":true}'});
  item({type:'function_call',name:'exec',arguments:'private data',call_id:'irrelevant'});
  const prompt = poll(20000).sessions[0];
  assert.equal(prompt.state, 'needs_input');
  assert.deepEqual(prompt.decision.options,['List','Grid']);
  assert(!JSON.stringify(prompt).includes('private data'));
  const reply = id => item({type:'message',role:'user',content:[{type:'input_text',
    text:'<send_user_message_question_reply>\n'+JSON.stringify([{questionItemId:JSON.stringify(['request_user_input_async',id,0])}])+
      '\n</send_user_message_question_reply>\n'}]});
  reply('another');
  assert.equal(poll(21000).sessions[0].state,'needs_input');
  reply('call_test');
  assert.equal(poll(22000).sessions[0].state,'working');
  item({...question,name:'request_user_input',arguments:JSON.stringify({questions:[{question:'Enter your API key?'}]})});
  const sensitive = poll(23000).sessions[0];
  assert.equal(sensitive.state,'needs_input');
  assert(!sensitive.decision.question);
  item({type:'function_call_output',call_id:'call_test',output:'private data'});
  assert.equal(poll(24000).sessions[0].state,'working');
  item(question);
  fs.appendFileSync(file,line('task_complete',25000));
  assert.equal(poll(26000).sessions[0].state,'done');
  assert.equal(poll(700000).sessions.length,0);
  t.close();
  console.log('Desktop source tests passed');
} finally {
  fs.rmSync(home,{recursive:true,force:true});
}
})().catch(e => { console.error(e); process.exitCode = 1; });
