#!/usr/bin/perl
# A program that will not stop when asked (helper.t: Helper::end escalates to KILL).
$SIG{TERM} = "IGNORE";
sleep 30;
