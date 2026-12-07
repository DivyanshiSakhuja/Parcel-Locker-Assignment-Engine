# JAVA-P072 Parcel Locker Assignment Engine
Java 17 + MySQL + JDBC academic prototype.

## Setup
1. Install JDK 17, Maven and MySQL Server.
2. Run `database/schema.sql` in MySQL Workbench.
3. Edit `Database.java` and replace `YOUR_MYSQL_PASSWORD`.
4. Open this folder as a Maven project in IntelliJ IDEA/Eclipse/VS Code.
5. Run `com.parcel.locker.Main`.

## Features
View compartments; register parcels; FIFO waiting queue; best-fit allocation; pickup-code collection; compartment release; occupied, pending, overdue and utilization reports.

## Concepts
OOP nested domain classes; HashMap keyed by IDs; Queue for waiting parcels; synchronized allocation/collection; JDBC prepared statements and transactions; Streams for reports.

## Demo overdue rule
The prototype marks parcels overdue after 48 hours from arrival while still assigned.

## Academic prototype note
The pickup code is a six-digit demo code. A production deployment should use a cryptographically secure generator, hashed code storage, expiry and rate limiting. Java synchronization protects a single running process; multi-instance deployment also needs database-level coordination and constraints.
