-- 2.91.37: preserve memorization mark positions across legacy clients.
-- Apply only after the disposable PostgreSQL fixture and Android/Web compatibility gates.
begin;
set local lock_timeout='5s';
set local statement_timeout='60s';

create or replace function public.aa_mushaf_marks_guard_v1()
returns trigger language plpgsql set search_path='' as $guard$
declare old_m jsonb; m jsonb; changed boolean:=false; k text;
begin
 m:=new.selection_data->'mushaf_marks_v1';
 if tg_op='UPDATE' then
  old_m:=old.selection_data->'mushaf_marks_v1';
  -- Compare the authoritative scope, not display labels or derived scores.
  foreach k in array array['student_id','session_id','activity_type','input_method','start_surah','start_ayah','end_surah','end_ayah','start_page','end_page','pages_count','mistakes','prompts','selected_surahs'] loop
   if to_jsonb(old)->k is distinct from to_jsonb(new)->k then changed:=true; end if;
  end loop;
  foreach k in array array['qcf_line_keys','quran_segments','selected_juz','selected_surahs'] loop
   if coalesce(old.selection_data->k,'[]'::jsonb) is distinct from coalesce(new.selection_data->k,'[]'::jsonb) then changed:=true; end if;
  end loop;
  if old_m is not null and m is null then
   -- A known, explicitly cleared record may leave the marks contract when its scope changes.
   -- Keep the empty revision on note-only edits; never discard unknown formats or historical limit flags.
   if changed and old_m->>'version'='1' and old_m->>'scheme'='qcf_v2_saw'
      and old_m->'marks'='[]'::jsonb
      and coalesce(old.selection_data->'over_limit_pages','[]'::jsonb)='[]'::jsonb then
    return new;
   end if;
   if changed then raise exception 'mushaf marks exist; update app before editing range or counts' using errcode='PT409'; end if;
   new.selection_data:=jsonb_set(new.selection_data,'{mushaf_marks_v1}',old_m,true);
   if old.selection_data ? 'over_limit_pages' then
    new.selection_data:=jsonb_set(new.selection_data,'{over_limit_pages}',old.selection_data->'over_limit_pages',true);
   else new.selection_data:=new.selection_data-'over_limit_pages'; end if;
   return new;
  end if;
 end if;
 if m is null then return new; end if;
 if jsonb_typeof(m) is distinct from 'object' or m->>'version' is distinct from '1' or m->>'scheme' is distinct from 'qcf_v2_saw'
 or new.activity_type::text='tilawah' or coalesce(m->>'revision','') !~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
 or not (m ? 'base_revision') or jsonb_typeof(m->'marks') is distinct from 'array'
 or jsonb_typeof(new.selection_data->'over_limit_pages') is distinct from 'array' then
  raise exception 'unsupported mushaf marks; update app' using errcode='PT409';
 end if;
 if jsonb_array_length(m->'marks')>12000 or octet_length(m::text)>1500000 then raise exception 'mushaf mark payload too large' using errcode='22023'; end if;
 if old_m is not null then
  if old_m->>'version' is distinct from '1' then raise exception 'unsupported existing mushaf marks' using errcode='PT409'; end if;
  if old_m->>'revision'=m->>'revision' then
   if changed or old_m is distinct from m or old.selection_data->'over_limit_pages' is distinct from new.selection_data->'over_limit_pages'
       or old.teacher_note is distinct from new.teacher_note then
    raise exception 'mushaf revision reused with different content' using errcode='PT409';
   end if;
   return new;
  end if;
  if m->>'base_revision' is distinct from old_m->>'revision' then
   raise exception 'mushaf marks changed on another device; reload before editing' using errcode='PT409';
  end if;
 elsif m->>'base_revision' is not null then
  raise exception 'unknown base revision; reload before editing' using errcode='PT409';
 end if;
 -- Validate compact payload; no new public tables or permission grants.
 if exists(select 1 from jsonb_array_elements(m->'marks') x
   where jsonb_typeof(x) is distinct from 'object'
    or coalesce(x->>'id','') !~ '^([1-9][0-9]{0,2}):([1-9][0-9]{0,2}):([1-9][0-9]{0,2})$'
    or coalesce(x->>'type','') not in ('Mistake','Prompt')
    or coalesce(x->>'kind','') not in ('Word','Harakah','AyahStart')
    or coalesce(x->>'page','') !~ '^[1-9][0-9]{0,2}$'
    or coalesce(x->>'span','') !~ '^[0-9]{1,10}$'
    or case when coalesce(x->>'page','') ~ '^[1-9][0-9]{0,2}$' then
        (x->>'page')::int not between 1 and 604 or
        (new.start_page is not null and new.end_page is not null and
        (x->>'page')::int not between floor(least(new.start_page,new.end_page)) and ceil(greatest(new.start_page,new.end_page)))
       else true end
    or case when coalesce(x->>'span','') ~ '^[0-9]{1,10}$' then (x->>'span')::bigint>1000000000 else true end
    or case when coalesce(x->>'id','') ~ '^[1-9][0-9]{0,2}:' then split_part(x->>'id',':',1)::int>114 else true end
 ) or exists(select 1 from jsonb_array_elements(m->'marks') x group by x->>'id' having count(*)>1) then
  raise exception 'invalid mushaf mark' using errcode='22023';
 end if;
 if exists(select 1 from jsonb_array_elements_text(new.selection_data->'over_limit_pages') p
  where case when p ~ '^[1-9][0-9]{0,2}$' then p::int not between 1 and 604 else true end) then
  raise exception 'invalid mushaf over-limit page' using errcode='22023';
 end if;
 return new;
end $guard$;
revoke all on function public.aa_mushaf_marks_guard_v1() from public,anon,authenticated;
drop trigger if exists aa_mushaf_marks_guard_v1 on public.recitation_entries;
create trigger aa_mushaf_marks_guard_v1 before insert or update on public.recitation_entries
 for each row execute function public.aa_mushaf_marks_guard_v1();

-- Keep the original V7 trigger; cover only non-tilawah selection-data-only changes.
-- The aa_ guard runs first. Existing V7 and tilawah triggers remain intact.
drop trigger if exists recitation_mushaf_scoring_trigger on public.recitation_entries;
create trigger recitation_mushaf_scoring_trigger before update of selection_data on public.recitation_entries
 for each row when (new.activity_type::text<>'tilawah'
 and (old.selection_data ? 'mushaf_marks_v1' or new.selection_data ? 'mushaf_marks_v1')
 and (old.selection_data->'over_limit_pages' is distinct from new.selection_data->'over_limit_pages'
   or old.selection_data->'qcf_line_keys' is distinct from new.selection_data->'qcf_line_keys'))
 execute function public.compute_recitation_scoring();
notify pgrst,'reload schema';
commit;
