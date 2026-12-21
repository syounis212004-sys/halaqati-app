-- Add structural validation to the deployed scope guard, preserving its version-specific
-- word map, revision checks, grants, RLS and exact historical exceptions.
begin;
set local lock_timeout = '3s';
do $install$
declare
  def text := pg_get_functiondef('public.aa_mushaf_marks_guard_v1()'::regprocedure);
  anchor constant text := 'if old_by_id->(mark->>''id'')=mark then continue; end if;';
  checks constant text := $checks$
  -- HALAQATI_103_BEGIN
  if (mark ? 'whole_prompt' and
        (jsonb_typeof(mark->'whole_prompt') is distinct from 'boolean'
         or mark->>'type'<>'Prompt' or mark->>'kind'<>'Harakah'))
    or (mark->>'kind'='AyahStart' and split_part(mark->>'id',':',3)<>'1')
    or (mark ? 'dk_index') <> (mark ? 'dk_code')
    or (mark ? 'dk_version' and (not (mark ? 'dk_index')
        or jsonb_typeof(mark->'dk_version') is distinct from 'string'
        or (mark->>'dk_version') !~ '^[A-Za-z0-9._-]{1,96}$'))
    or (mark ? 'dk_index' and (
        mark->>'kind'='AyahStart'
        or jsonb_typeof(mark->'dk_index') is distinct from 'number'
        or (mark->>'dk_index') !~ '^(0|[1-9][0-9]{0,3})$'
        or (mark->>'dk_index')::numeric>1023
        or jsonb_typeof(mark->'dk_code') is distinct from 'number'
        or (mark->>'dk_code') !~ '^[1-9][0-9]{0,6}$'
        or (mark->>'dk_code')::numeric>1114111))
  then raise exception 'invalid mushaf focus metadata' using errcode='22023'; end if;
  -- HALAQATI_103_END
$checks$;
begin
  if position('HALAQATI_103_BEGIN' in def)>0 then return; end if;
  if array_length(string_to_array(def,anchor),1)<>2 then raise exception 'unexpected scope guard'; end if;
  execute replace(def,anchor,anchor||checks);
end $install$;
commit;
