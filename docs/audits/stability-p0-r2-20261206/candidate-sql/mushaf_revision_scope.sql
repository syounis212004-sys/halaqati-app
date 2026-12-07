CREATE OR REPLACE FUNCTION public.aa_mushaf_marks_guard_v1()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
declare old_m jsonb; m jsonb; changed boolean:=false; k text; keys jsonb; extra_pages int[]:='{}'::int[];
begin
 m:=new.selection_data->'mushaf_marks_v1';
 if tg_op='UPDATE' then
  old_m:=old.selection_data->'mushaf_marks_v1';
  -- Compare the authoritative scope, not display labels or derived scores.
  foreach k in array array['student_id','session_id','activity_type','input_method','start_surah','start_ayah','end_surah','end_ayah','start_page','end_page','pages_count','mistakes','prompts','selected_surahs'] loop
   if to_jsonb(old)->k is distinct from to_jsonb(new)->k then changed:=true; end if;
  end loop;
  foreach k in array array['qcf_line_keys','quran_segments','selected_juz','selected_surahs','quran_traversal_direction'] loop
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
 elsif tg_op='UPDATE' and m->>'base_revision' is not null then
  raise exception 'unknown base revision; reload before editing' using errcode='PT409';
 end if;
 -- Ordered first/last pages are not extrema for reversed or explicit segments.
 -- Use exact page membership for a coherent ordered QCF selection, not its bounding interval.
 if new.start_page is not null and new.end_page is not null
    and new.selection_data->>'quran_traversal_direction' in ('REVERSE_SURAH_ORDER','EXPLICIT_SEGMENTS')
    and jsonb_typeof(new.selection_data->'qcf_line_keys')='array' then
   keys:=new.selection_data->'qcf_line_keys';
   if jsonb_array_length(keys) between 1 and 1200
     and not exists(select 1 from jsonb_array_elements(keys) j where
       jsonb_typeof(j) is distinct from 'string' or
       case when (j#>>'{}') ~ '^[1-9][0-9]{0,2}:([1-9]|1[0-5])$'
         then split_part(j#>>'{}',':',1)::int not between 1 and 604 else true end)
   then
     if split_part(keys->>0,':',1)::int=new.start_page
        and split_part(keys->>(jsonb_array_length(keys)-1),':',1)::int=new.end_page
        and new.pages_count is not null
        and abs(new.pages_count-jsonb_array_length(keys)::numeric/15)<=0.01
        and jsonb_array_length(keys)=(select count(distinct v) from jsonb_array_elements_text(keys) v)
     then
       select coalesce(array_agg(distinct split_part(v,':',1)::int),'{}'::int[]) into extra_pages
       from jsonb_array_elements_text(keys) v;
     end if;
   end if;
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
        case when cardinality(extra_pages)>0 then not ((x->>'page')::int=any(extra_pages))
              else (x->>'page')::int not between floor(least(new.start_page,new.end_page)) and ceil(greatest(new.start_page,new.end_page)) end)
       else true end
    or case when coalesce(x->>'span','') ~ '^[0-9]{1,10}$' then (x->>'span')::bigint>1000000000 else true end
    or case when coalesce(x->>'id','') ~ '^[1-9][0-9]{0,2}:' then split_part(x->>'id',':',1)::int>114 else true end
 ) or exists(select 1 from jsonb_array_elements(m->'marks') x group by x->>'id' having count(*)>1) then
  raise exception 'invalid mushaf mark' using errcode='22023';
 end if;
 if exists(select 1 from jsonb_array_elements_text(new.selection_data->'over_limit_pages') p
  where case when p ~ '^[1-9][0-9]{0,2}$' then p::int not between 1 and 604
     or (cardinality(extra_pages)>0 and not (p::int=any(extra_pages)))
     else true end) then
  raise exception 'invalid mushaf over-limit page' using errcode='22023';
 end if;
 return new;
end $function$;
-- A BEFORE INSERT trigger cannot tell whether ON CONFLICT will actually insert.
-- Revision checks on an existing row stay in BEFORE UPDATE. A real insertion
-- with a base revision must fail (including after the target has been deleted).
CREATE OR REPLACE FUNCTION public.aa_mushaf_require_new_revision_on_insert_v1()
RETURNS trigger LANGUAGE plpgsql SET search_path TO '' AS $guard$
BEGIN
 IF NEW.selection_data->'mushaf_marks_v1'->>'base_revision' IS NOT NULL THEN
  RAISE EXCEPTION 'unknown base revision; reload before editing' USING ERRCODE='PT409';
 END IF;
 RETURN NEW;
END $guard$;
REVOKE ALL ON FUNCTION public.aa_mushaf_require_new_revision_on_insert_v1() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS aa_mushaf_require_new_revision_on_insert_v1 ON public.recitation_entries;
CREATE TRIGGER aa_mushaf_require_new_revision_on_insert_v1 AFTER INSERT ON public.recitation_entries
FOR EACH ROW EXECUTE FUNCTION public.aa_mushaf_require_new_revision_on_insert_v1();
