-- Deliberately wrong score for the RED fixture test. Never installed in the application.
create temp table prayer_score_session_marker(id int);
create function pg_temp.prayer_score(int,int,int,int,int,int,boolean,int,int)
returns table(points int,counted int,effective int,recorded int,eligible boolean,complete boolean,ready boolean)
language sql immutable as $$ select 0,0,0,0,false,false,false $$;
