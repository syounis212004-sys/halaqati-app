-- Read-only predicate regression. Every row must be passed=true.
-- Does not execute registration/approval RPCs; run those with synthetic fixtures in staging.
with cases(label,actor_scope,student_scope,guardian_scope,actor_role,assigned,owner,id_ok,dob_ok,active_student,expected_match,expected_review) as (
values
 ('independent correct',null::uuid,null::uuid,null::uuid,'teacher',true,false,true,true,true,true,true),
 ('independent wrong ID',null,null,null,'teacher',true,false,false,true,true,false,true),
 ('independent wrong DOB',null,null,null,'teacher',true,false,true,false,true,false,true),
 ('independent inactive',null,null,null,'teacher',true,false,true,true,false,false,true),
 ('independent unrelated teacher',null,null,null,'teacher',false,false,true,true,true,true,false),
 ('independent non-owner admin',null,null,null,'admin',false,false,true,true,true,true,false),
 ('independent platform owner',null,null,null,'admin',false,true,true,true,true,true,true),
 ('scoped correct','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000001','teacher',true,false,true,true,true,true,true),
 ('scoped reviewer other tenant','00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000001','teacher',true,false,true,true,true,true,false),
 ('independent guardian scoped student',null,'00000000-0000-0000-0000-000000000001',null,'teacher',true,false,true,true,true,false,false),
 ('scoped guardian independent student','00000000-0000-0000-0000-000000000001',null,'00000000-0000-0000-0000-000000000001','teacher',true,false,true,true,true,false,false),
 ('cross scope guardian','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000002','admin',false,true,true,true,true,false,false)
), tested as (
select label,expected_match,expected_review,
(id_ok and dob_ok and active_student and student_scope is not distinct from guardian_scope) actual_match,
((actor_role='admin' or (actor_role='teacher' and assigned)) and
(owner or coalesce(student_scope=actor_scope,false) or (actor_role='teacher' and actor_scope is null and student_scope is null))
and guardian_scope is not distinct from student_scope) actual_review
from cases)
select label,actual_match=expected_match and actual_review=expected_review passed from tested;
