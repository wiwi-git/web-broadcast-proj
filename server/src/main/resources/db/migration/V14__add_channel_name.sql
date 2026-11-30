-- Channel 이름. 처음에는 닉네임이고 Owner가 바꿀 수 있다. 다른 Channel과 같아도 된다
alter table app_user add column channel_name varchar(30);
update app_user set channel_name = nickname;
alter table app_user alter column channel_name set not null;
