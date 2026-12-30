-- Rollback note: restores prior approval-based guardian link behavior.
drop function if exists public.rc_request_student_link(text);
drop function if exists public.rc_instant_link_by_national_id(uuid, text, text);
-- Re-apply previous rc_request_guardian_link and rc_complete_signup from git history if rolling back.
