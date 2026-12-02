create table staff_credential (
    username varchar(80) primary key,
    password_hash varchar(100) not null
);
