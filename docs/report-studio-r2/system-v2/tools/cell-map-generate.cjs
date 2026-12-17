/* Generates temporary marked reference PDFs, not golden or publishable reports. */
const {spawn}=require('child_process'),fs=require('fs'),path=require('path');
const output=process.argv[2];if(!output){console.error('Usage: node cell-map-generate.cjs OUTPUT_DIR (temporary, outside published reports)');process.exit(2)}
fs.mkdirSync(output,{recursive:true});
const ids='summary_compact summary_analytic recitation_matrix recitation_log weekly monthly plans individual guardian student_trend attendance behavior_individual behavior_group points leaders awards program course_completion competition'.split(' ');
const todo=ids.flatMap(id=>['short','medium','long'].map(size=>[id,size]));let failures=0,completed=0;
(async()=>{async function worker(){while(todo.length){const [id,size]=todo.shift();await new Promise(resolve=>{const p=spawn('node',[path.join(__dirname,'cell-map-probe.cjs'),id,size,path.join(output,`${id}-${size}`)],{stdio:'ignore'});p.on('error',e=>{failures++;console.error(id,size,e.message);resolve()});p.on('exit',code=>{if(code){failures++;console.error('FAIL',id,size,code)}else completed++;resolve()})})}}await Promise.all([worker(),worker(),worker()]);console.log(`generated=${completed} failed=${failures} expected=57`);if(failures||completed!==57)process.exitCode=1})()
